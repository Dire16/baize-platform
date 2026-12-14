package com.baize.agent;

import com.baize.audit.AuditLogService;
import com.baize.common.*;
import com.baize.extraction.MaterialParserService;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.util.*;

@RestController
@RequestMapping("/api/workspace")
@RequiredArgsConstructor
public class WorkspaceController {
    private final WorkspaceService workspace;
    private final WorkspaceDecisionService decision;
    private final ObjectMapper json;
    private final OntologyKernelService ontology;
    private final AuditLogService audit;
    private final FourDimPermissionGuard guard;
    private final MaterialParserService parser;

    @Value("${baize.security.demo-quick-switch-enabled:false}")
    private boolean demoEnabled;

    @PostMapping(value="/decision", produces="application/x-ndjson")
    public void decide(@RequestBody WorkspaceDecisionService.Request request, HttpServletResponse response) throws IOException {
        var ctx = UserContextHolder.require();
        workspace.requireScope(ctx,request.scopeId());
        response.setContentType("application/x-ndjson;charset=UTF-8");
        response.setHeader("Cache-Control","no-store");
        response.setHeader("X-Accel-Buffering","no");
        var out=response.getWriter();
        try {
            var data=decision.decide(request,ctx,label->write(out,Map.of("step",label)));
            write(out,ApiResponse.ok(data));
        } catch(BizException ex) {
            write(out,ApiResponse.fail(ex.getErrorCode().getCode(),ex.getMessage(),ex.getAuditMeta()));
        } catch(UncheckedIOException disconnected) {
            // The caller stopped the read-only consultation.
        }
    }

    private void write(PrintWriter out,Object event) {
        try {
            out.println(json.writeValueAsString(event));
            out.flush();
            if(out.checkError())throw new IOException("client disconnected");
        } catch(IOException e) { throw new UncheckedIOException(e); }
    }

    @GetMapping("/scopes")
    public ApiResponse<?> scopes() {
        return ApiResponse.ok(workspace.scopes(UserContextHolder.require()));
    }

    @GetMapping("/bootstrap")
    public ApiResponse<?> bootstrap(@RequestParam String scopeId) {
        var ctx = UserContextHolder.require();
        var scope = workspace.requireScope(ctx,scopeId);
        if ("GENERAL".equals(scope.industryDomain())) return ApiResponse.ok(Map.of("events",List.of(),"todos",List.of()));
        var events = ontology.queryInstances("Incident",Map.of("depotId",scope.depotId(),"industryDomain",scope.industryDomain()),ctx);
        return ApiResponse.ok(Map.of("events",events, "todos", workspace.todos(scope,ctx)));
    }

    @GetMapping("/detail")
    public ApiResponse<?> detail(@RequestParam String scopeId, @RequestParam String instanceCode) {
        var ctx = UserContextHolder.require();
        return ApiResponse.ok(workspace.detail(workspace.requireScope(ctx,scopeId),instanceCode,ctx));
    }

    @PostMapping("/demo/incident")
    public ApiResponse<?> newDemo() {
        var ctx = UserContextHolder.require();
        if (!demoEnabled || !ctx.isDemoPreset() || !"EMP_ZHANG".equals(ctx.getUserCode())) {
            throw new BizException(ErrorCode.DEMO_SWITCH_DISABLED, "当前身份不能创建演示事件");
        }
        var scope = workspace.requireScope(ctx,"DEPOT_WEST/TRANSIT");
        guard.assertActionAccess(ctx,"ACTION_DISPATCH_WORKORDER",scope.depotId(),null);
        var source = workspace.incident(ctx,scope,"INC-WEST-2026-001");
        // A fresh incident inherits the fault facts, never a previous dispatch or repair.
        var props = new HashMap<>(source.getProperties());
        props.keySet().retainAll(Set.of("assetCode","lineOrZone","faultCode","faultSummary","affectedPassengers","estimatedCost"));
        props.put("demo",true);
        var created = ontology.createInstance(Map.of("title","演示 · " + source.getTitle(), "depotId",scope.depotId(),
                "industryDomain",scope.industryDomain(), "severity",source.getSeverity(),"properties",props),ctx);
        return ApiResponse.ok(created);
    }

    @PostMapping("/attachments")
    public ApiResponse<?> upload(@RequestParam String scopeId, @RequestParam MultipartFile file) throws IOException {
        var ctx = UserContextHolder.require();
        workspace.requireScope(ctx,scopeId);
        String name = Objects.toString(file.getOriginalFilename(),"").trim();
        String ext = name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        if (file.isEmpty() || file.getSize()>20L*1024*1024 || !Set.of("jpg","jpeg","png","pdf","docx","txt","xlsx","csv").contains(ext)) {
            throw new BizException(ErrorCode.BAD_REQUEST,"请添加 20 MB 以内的图片、PDF、Word、表格或文本");
        }
        String preview = "";
        if (Set.of("jpg","jpeg","png").contains(ext)) {
            try (var input=file.getInputStream()) {
                String header=HexFormat.of().formatHex(input.readNBytes(8));
                if (!(ext.equals("png") ? header.equals("89504e470d0a1a0a") : header.startsWith("ffd8ff"))) {
                    throw new BizException(ErrorCode.BAD_REQUEST,"图片内容与格式不符");
                }
            }
        } else {
            var parsed=parser.parseUploadedMaterial(file,ctx);
            preview=Objects.toString(parsed.get("extractedText"),"").strip();
        }
        // Session-only inspection. No permanent upload and no forwarding files to the model.
        String trace=audit.recordAllowed(ctx,"QUERY_TRACE","WORKSPACE_FILE","工作台解析附件",List.of(),
                Map.of("scopeId",scopeId,"type",ext,"size",file.getSize()));
        return ApiResponse.ok(Map.of("preview",preview.substring(0,Math.min(preview.length(),4000)),"traceId",trace));
    }
}
