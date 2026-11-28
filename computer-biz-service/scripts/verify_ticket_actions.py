# -*- coding: utf-8 -*-
"""回复 / 转交 / 重开 三个接口的端到端验证（用 UTF-8 发中文，避免 PowerShell 控制台乱码）。"""
import json
import sys
import urllib.error
import urllib.request

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"


def call(method, path, body=None, user="2", role="CUSTOMER", dept="1"):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("X-User-Id", user)
    req.add_header("X-Role", role)
    req.add_header("X-Dept-Id", dept)
    if data is not None:
        req.add_header("Content-Type", "application/json; charset=utf-8")
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            text = resp.read().decode("utf-8")
            return resp.status, (json.loads(text) if text else None)
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode("utf-8") or "{}")


def show(tag, status, payload):
    print(f"\n[{tag}] HTTP {status}")
    print(json.dumps(payload, ensure_ascii=False, indent=2))


# 1. 客服 5 在 ASSIGNED 的单上回复：应回填 first_response_at 并进入 PROCESSING
status, body = call("POST", "/api/tickets/TK202611280002/messages",
                    {"content": "已收到，正在排查导出超时的原因", "source": "MANUAL"},
                    user="5", role="AGENT")
show("客服 5 回复", status, body)

# 2. 看这张单的状态与首响时间
status, body = call("GET", "/api/tickets/TK202611280002", user="5", role="AGENT")
print(f"\n[单据状态] HTTP {status}  status={body.get('status')}")
print(json.dumps(body, ensure_ascii=False, indent=2))

# 3. 统计里的平均首响应该不再是空
status, body = call("GET", "/api/stats/overview", user="1", role="ADMIN")
print(f"\n[统计] avgFirstResponseMinutes={body.get('avgFirstResponseMinutes')} "
      f"avgResolveMinutes={body.get('avgResolveMinutes')}")

# 4. 转交：客服 5 转给客服 4
status, body = call("POST", "/api/tickets/TK202611280002/transfer",
                    {"assigneeId": 4, "reason": "不是我的方向，转给小林"},
                    user="5", role="AGENT")
show("转交给客服 4", status, body)

# 5. 重开：客户 2 重开已关闭的 001
status, body = call("POST", "/api/tickets/TK202611280001/reopen",
                    {"reason": "问题又出现了"}, user="2", role="CUSTOMER")
show("客户重开 001", status, body)

# 6. 再重开一次应该被拒（上限 1 次）
status, body = call("POST", "/api/tickets/TK202611280001/reopen",
                    {"reason": "再试一次"}, user="2", role="CUSTOMER")
show("重复重开（应 422）", status, body)
