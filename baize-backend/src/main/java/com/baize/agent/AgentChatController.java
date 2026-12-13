package com.baize.agent;

import com.baize.audit.AuditLogService;
import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/**
 * 智能协同工作台对话入口（极简裸对话直连，暂不附加 systemPrompt 及额外采样参数）。
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentChatController {

    private final OpenAiCompatibleLlmClient llmClient;
    private final FourDimPermissionGuard permissionGuard;
    private final AuditLogService auditLogService;

    @PostMapping("/chat")
    public ApiResponse<Map<String, Object>> chat(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        String userMessage = body.get("message") != null ? String.valueOf(body.get("message")).trim() : "";
        if (userMessage.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "对话内容不能为空");
        }

        // 前置四维权限硬防线：即便走自由对话，探查未授权财务机密库或跨场站数据也由 Java 后端强制拦截
        if ((userMessage.contains("财务") || userMessage.contains("招采") || userMessage.contains("标底"))
                && !ctx.hasAllScope(ctx.getAllowedKbIds())
                && !ctx.getAllowedKbIds().contains("KB_FIN_SECRET")) {
            permissionGuard.assertKbAccess(ctx, "KB_FIN_SECRET");
        }
        if (userMessage.contains("城东")
                && !ctx.hasAllScope(ctx.getAllowedDepotIds())
                && !ctx.getAllowedDepotIds().contains("DEPOT_EAST")) {
            permissionGuard.assertDepotAccess(ctx, "DEPOT_EAST");
        }

        // 暂不注入 systemPrompt、history、max_tokens、temperature 等任何额外参数，避免触发公司 API 网关风控 400；
        // 先保持最纯净的裸对话直连，后续再讨论业务本体调用接入方式。
        OpenAiCompatibleLlmClient.LlmResponse llmResp = llmClient.chatSimple(
                ModelRegistry.selection(Objects.toString(body.get("model"),""), Objects.toString(body.get("reasoningEffort"),"")), userMessage);

        String reply;
        boolean llmUsed = llmResp.success();
        String modelUsed = llmUsed ? llmResp.model() : "offline-deterministic";
        if (llmUsed && !llmResp.content().isBlank()) {
            reply = llmResp.content();
        } else {
            reply = String.format(
                    "您好 %s（%s · %s）！当前已自动切换至离线确定性兜底模式（原因：%s）。您仍可点击左侧本体事件查看白泽图谱、测试四维越权红牌拦截或使用编排台与萃取工作台。",
                    ctx.getDisplayName(), ctx.getRoleName(), ctx.getDepotName(),
                    llmResp.errorMessage() != null ? llmResp.errorMessage() : "未启用远程模型"
            );
        }

        String traceId = auditLogService.recordAllowed(
                ctx,
                "QUERY_TRACE",
                "AGENT_CHAT:" + modelUsed,
                String.format("%s 发起智能对话（模型 %s，%dms）：%s",
                        ctx.getDisplayName(), modelUsed, llmResp.elapsedMs(),
                        userMessage.length() > 40 ? userMessage.substring(0, 40) + "..." : userMessage),
                List.of(),
                Map.of("model", modelUsed, "llmUsed", llmUsed, "totalTokens", llmResp.totalTokens())
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reply", reply);
        result.put("model", modelUsed);
        result.put("llmUsed", llmUsed);
        result.put("elapsedMs", llmResp.elapsedMs());
        result.put("totalTokens", llmResp.totalTokens());
        result.put("traceId", traceId);
        return ApiResponse.ok(result);
    }
}
