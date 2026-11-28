package org.example.computerbizservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.example.computerbizservice.entity.Agent;

@Mapper
public interface AgentMapper extends BaseMapper<Agent> {

    /**
     * 原子调整负载：+1 表示被分配/重开，-1 表示解决/取消。
     *
     * <p>★ 必须在 SQL 里算：读出来 +1 再写回会在并发下丢更新（和 poll_count 同一个坑）。
     * {@code GREATEST(..., 0)} 防止减成负数。{@code IF(delta > 0, NOW(3), last_assigned_at)}
     * 让"最后一次被分配时间"只在 +1 时刷新，用于"最久没分到"排序。
     */
    @Update("""
            UPDATE agent
               SET current_load = GREATEST(current_load + #{delta}, 0),
                   last_assigned_at = IF(#{delta} > 0, NOW(3), last_assigned_at)
             WHERE id = #{agentId}
            """)
    int addLoad(@Param("agentId") Long agentId, @Param("delta") int delta);
}
