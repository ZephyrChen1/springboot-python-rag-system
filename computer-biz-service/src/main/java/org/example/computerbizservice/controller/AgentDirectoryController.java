package org.example.computerbizservice.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.computerbizservice.entity.Agent;
import org.example.computerbizservice.entity.User;
import org.example.computerbizservice.mapper.AgentMapper;
import org.example.computerbizservice.mapper.UserMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 客服名录：转交时选人用，避免手填 userId。 */
@RestController
@RequestMapping("/api/agents")
@RequiredArgsConstructor
public class AgentDirectoryController {

    private final AgentMapper agentMapper;
    private final UserMapper userMapper;

    @GetMapping
    public List<Map<String, Object>> list() {
        List<Agent> agents = agentMapper.selectList(Wrappers.<Agent>lambdaQuery()
                .orderByAsc(Agent::getCurrentLoad));
        List<User> users = userMapper.selectBatchIds(agents.stream().map(Agent::getUserId).toList());
        Map<Long, String> names = users.stream()
                .collect(java.util.stream.Collectors.toMap(User::getId, u ->
                        u.getDisplayName() == null ? u.getUsername() : u.getDisplayName()));

        return agents.stream().map(a -> Map.<String, Object>of(
                "agentId", a.getId(),
                "userId", a.getUserId(),
                "name", names.getOrDefault(a.getUserId(), "用户 " + a.getUserId()),
                "status", a.getStatus(),
                "currentLoad", a.getCurrentLoad(),
                "maxLoad", a.getMaxLoad()
        )).toList();
    }
}
