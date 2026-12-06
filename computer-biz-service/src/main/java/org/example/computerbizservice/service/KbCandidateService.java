package org.example.computerbizservice.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.computerbizservice.client.RagClient;
import org.example.computerbizservice.dto.response.rag.FileUploadResp;
import org.example.computerbizservice.dto.response.rag.TaskQueryResp;
import org.example.computerbizservice.entity.KbCandidate;
import org.example.computerbizservice.entity.KbDocument;
import org.example.computerbizservice.entity.Ticket;
import org.example.computerbizservice.exception.TicketException;
import org.example.computerbizservice.mapper.KbCandidateMapper;
import org.example.computerbizservice.mapper.KbDocumentMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识候选的审核闭环：解决工单 → 生成候选 → 审核 → 真正入库 → 变成可检索的文档。
 *
 * <p>★ 审核通过时会真的调 Python 的 {@code /v1/kb/upload}，不是只写一行登记。
 * 只写登记的话，"沉淀完能查到吗"这句话就答不上来 —— 那等于没有闭环。
 *
 * <p>入库是同步调用：审核是低频人工操作，等几秒可以接受；
 * 换来的是"通过即生效"，不会出现"审核通过了但还没入库"的中间态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbCandidateService {

    private final KbCandidateMapper candidateMapper;
    private final KbDocumentMapper documentMapper;
    private final RagClient ragClient;

    /** 提交频率：同一人 10 分钟内最多 5 次（防刷） */
    private static final int SUBMIT_LIMIT = 5;
    private static final long SUBMIT_WINDOW_MS = 10 * 60 * 1000L;
    private final java.util.Map<Long, java.util.Deque<Long>> submitHistory = new java.util.concurrent.ConcurrentHashMap<>();

    /** 解决工单时调用：同一张单只生成一条候选 */
    @Transactional
    public void createFromTicket(Ticket ticket) {
        if (ticket == null) {
            return;
        }
        Long exists = candidateMapper.selectCount(Wrappers.<KbCandidate>lambdaQuery()
                .eq(KbCandidate::getTicketId, ticket.getId()));
        if (exists != null && exists > 0) {
            return;
        }
        String resolution = ticket.getResolution() == null ? "" : ticket.getResolution();
        if (resolution.isBlank()) {
            return;
        }
        KbCandidate c = new KbCandidate();
        c.setTicketId(ticket.getId());
        c.setSource("TICKET");
        c.setTitle(truncate(ticket.getTitle(), 200));
        c.setContent("【问题】" + ticket.getContent() + "\n\n【解决方案】" + resolution);
        c.setStatus("PENDING");
        candidateMapper.insert(c);
        log.info("生成知识候选 id={} ticket={}", c.getId(), ticket.getTicketNo());
    }

    /**
     * 人工提交资料（客户/客服都可以）。落库为 PENDING，必须审核通过才入库。
     *
     * <p>为什么要走候选而不是直接上传：客户上传的东西不能直接影响检索结果，
     * 否则一份假文档就能改写对外口径。
     */
    @Transactional
    public KbCandidate submit(String title, String content, Long submitterId) {
        if (title == null || title.isBlank()) {
            throw TicketException.invalid("标题不能为空");
        }
        if (content == null || content.isBlank()) {
            throw TicketException.invalid("内容不能为空");
        }
        if (content.length() > 20000) {
            throw TicketException.invalid("内容过长（上限 20000 字）");
        }
        checkRateLimit(submitterId);
        KbCandidate c = new KbCandidate();
        c.setTitle(truncate(title.trim(), 200));
        c.setContent(content.trim());
        c.setSource("USER_SUBMIT");
        c.setSubmitterId(submitterId);
        c.setStatus("PENDING");
        candidateMapper.insert(c);
        log.info("用户 {} 提交知识候选 id={}", submitterId, c.getId());
        return c;
    }

    /** 我提交的资料（含审核结果与驳回原因）——提交人自己看 */
    public List<KbCandidate> mySubmissions(Long userId) {
        return candidateMapper.selectList(Wrappers.<KbCandidate>lambdaQuery()
                .eq(KbCandidate::getSubmitterId, userId)
                .orderByDesc(KbCandidate::getId)
                .last("LIMIT 50"));
    }

    public List<KbCandidate> list(String status) {
        return candidateMapper.selectList(Wrappers.<KbCandidate>lambdaQuery()
                .eq(status != null && !status.isBlank(), KbCandidate::getStatus, status)
                .orderByAsc(KbCandidate::getStatus)
                .orderByDesc(KbCandidate::getId)
                .last("LIMIT 100"));
    }

    /**
     * 审核。
     *
     * @param approve true=通过（真入库），false=驳回（必须写原因）
     */
    @Transactional
    public KbCandidate review(Long id, boolean approve, String reason, Long reviewerId) {
        KbCandidate c = candidateMapper.selectById(id);
        if (c == null) {
            throw new TicketException(HttpStatus.NOT_FOUND, "候选不存在：" + id);
        }
        if (!"PENDING".equals(c.getStatus())) {
            throw TicketException.invalid("该候选已审核过：" + c.getStatus());
        }

        String nextStatus;
        if (!approve) {
            if (reason == null || reason.isBlank()) {
                throw TicketException.invalid("驳回必须写原因");
            }
            nextStatus = "REJECTED";
        } else {
            nextStatus = "APPROVED";
        }

        // 条件更新：两个人同时审同一条，只有一个能改（0 行 → 409）
        int rows = candidateMapper.update(null, Wrappers.<KbCandidate>lambdaUpdate()
                .eq(KbCandidate::getId, id)
                .eq(KbCandidate::getStatus, "PENDING")
                .set(KbCandidate::getStatus, nextStatus)
                .set(KbCandidate::getReviewerId, reviewerId)
                .set(KbCandidate::getRejectReason, approve ? null : reason)
                .set(KbCandidate::getReviewedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new TicketException(HttpStatus.CONFLICT, "该候选已被其他人审核");
        }

        if (approve) {
            ingest(c);
        }
        return candidateMapper.selectById(id);
    }

    /** 真正写进知识库：先上传拿 job_id，再登记 kb_document（PUBLISHED） */
    private void ingest(KbCandidate c) {
        String filename = c.getTicketId() != null
                ? "kb-ticket-" + c.getTicketId() + ".txt"
                : "kb-candidate-" + c.getId() + ".txt";
        byte[] bytes = c.getContent().getBytes(StandardCharsets.UTF_8);
        FileUploadResp resp = ragClient.uploadText(filename, bytes);
        if (resp == null || resp.getJobId() == null || resp.getJobId().isBlank()) {
            throw new TicketException(HttpStatus.BAD_GATEWAY, "知识入库未被上游受理");
        }

        // 等入库终态：审核是低频人工操作，阻塞几秒换“通过即可检索”，值得。
        // 上限 60 秒，超时就把文档标成 DRAFT，让人知道“还没好”，而不是假装发布成功。
        boolean processed = waitUntilProcessed(resp.getJobId(), 60_000);

        KbDocument d = new KbDocument();
        // ★ 这里存的是入库 job_id，等能映射 LightRAG 的 doc_status key 之后再换
        d.setDocId(resp.getJobId());
        d.setTitle(c.getTitle());
        d.setDeptId(1L);
        d.setOwnerId(c.getReviewerId());
        d.setStatus(processed ? "PUBLISHED" : "DRAFT");
        d.setSource("TICKET");
        d.setSourceTicketId(c.getTicketId());
        d.setCharCount(c.getContent().length());
        d.setPublishedAt(LocalDateTime.now());
        documentMapper.insert(d);

        candidateMapper.update(null, Wrappers.<KbCandidate>lambdaUpdate()
                .eq(KbCandidate::getId, c.getId())
                .set(KbCandidate::getDocId, resp.getJobId()));
        log.info("知识候选 {} 已入库 job={}", c.getId(), resp.getJobId());
    }

    /**
     * 轮询入库任务直到终态。
     *
     * <p>为什么必须等：LightRAG 的 ainsert 即使实体抽取失败也会返回 job_id，
     * 只看“上传成功”会把失败当成功 —— 这是项目里踩过的坑（见 README 设计要点）。
     */
    private boolean waitUntilProcessed(String jobId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                TaskQueryResp q = ragClient.queryTask(jobId);
                if (q != null && Boolean.TRUE.equals(q.getDone())) {
                    String result = q.getResult() == null ? "" : q.getResult();
                    boolean ok = result.startsWith("[成功]") || result.startsWith("[跳过]");
                    if (!ok) {
                        log.warn("知识入库结束但未成功 job={} result={}", jobId, result);
                    }
                    return ok;
                }
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (Exception e) {
                log.warn("轮询入库进度失败 job={}: {}", jobId, e.toString());
                return false;
            }
        }
        log.warn("知识入库超时（60s）job={}，先标 DRAFT", jobId);
        return false;
    }

    private void checkRateLimit(Long userId) {
        long now = System.currentTimeMillis();
        java.util.Deque<Long> q = submitHistory.computeIfAbsent(userId, k -> new java.util.ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > SUBMIT_WINDOW_MS) {
                q.pollFirst();
            }
            if (q.size() >= SUBMIT_LIMIT) {
                throw TicketException.invalid("提交太频繁，请 10 分钟后再试");
            }
            q.addLast(now);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
