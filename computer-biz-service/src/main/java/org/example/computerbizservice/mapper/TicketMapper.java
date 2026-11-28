package org.example.computerbizservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.example.computerbizservice.entity.Ticket;

@Mapper
public interface TicketMapper extends BaseMapper<Ticket> {

    /**
     * 当天已用的最大单号，用于生成下一个序号。
     *
     * <p>这不是并发安全的号段（两个人同时建单会拿到同一个 max），所以调用方必须
     * 靠 uk_ticket_no 兜底：撞了唯一键就重试。单机演示够用，多实例要换号段表/Redis。
     */
    @Select("SELECT MAX(ticket_no) FROM ticket WHERE ticket_no LIKE CONCAT(#{prefix}, '%')")
    String maxTicketNo(@Param("prefix") String prefix);
}
