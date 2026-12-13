package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/agent/llm")
@RequiredArgsConstructor
public class LlmController {
    private final ModelRegistry registry;
    private final OpenAiCompatibleLlmClient llmClient;
    private final FourDimPermissionGuard guard;

    private void requireAdmin(){
        var ctx=UserContextHolder.require();
        guard.assertMenuAccess(ctx,"iam");
        if(!ctx.hasRole("CONFIG_ADMIN"))throw new BizException(ErrorCode.PERM_MENU_DENIED,"仅配置管理员可管理模型服务");
    }

    @GetMapping("/catalog")
    public ApiResponse<?> catalog(){
        UserContextHolder.require();
        return ApiResponse.ok(registry.choices());
    }
    @GetMapping("/settings")
    public ApiResponse<?> settings(){
        requireAdmin();
        return ApiResponse.ok(registry.adminView());
    }
    @PutMapping("/settings")
    public ApiResponse<?> save(@RequestBody ModelRegistry.Catalog catalog){
        requireAdmin();
        return ApiResponse.ok(registry.save(catalog));
    }

    @GetMapping("/status")
    public ApiResponse<?> status(){
        UserContextHolder.require();
        var t=registry.resolve("");
        return ApiResponse.ok(Map.of("configured",!t.key().isBlank(),"model",t.name(),"availableModels",registry.choices().get("models")));
    }

    @PostMapping("/ping")
    public ApiResponse<?> ping(@RequestBody(required=false) Map<String,String> request){
        requireAdmin();
        var body=request==null?Map.<String,String>of():request;
        String selection=ModelRegistry.selection(body.get("model"),body.get("reasoningEffort"));
        var res=llmClient.chatSimple(selection,"请仅回复 OK");
        boolean ok=res.success()&&!res.content().isBlank();
        return ApiResponse.ok(Map.of("success",ok,"model",res.model()==null?"":res.model(),
                "elapsedMs",res.elapsedMs(),"error",ok?"":res.errorMessage()==null?"模型没有返回正文":res.errorMessage()));
    }
}
