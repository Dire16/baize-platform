package com.baize.events;

import com.baize.audit.AuditLogService;
import com.baize.common.*;
import com.baize.security.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/events/messages")
@RequiredArgsConstructor
public class CollaborationController {
    private final FourDimPermissionGuard guard;
    private final UserOrgRepository users;
    private final JdbcTemplate db;
    private final AuditLogService audit;

    private UserContext viewer() {
        var ctx = UserContextHolder.require();
        guard.assertMenuAccess(ctx, "events");
        return ctx;
    }

    private UserContext sender() {
        var ctx = viewer();
        guard.assertMenuAccess(ctx, "workspace");
        return ctx;
    }

    static boolean eligible(UserContext from, UserContext to) {
        return !from.getUserCode().equals(to.getUserCode()) && to.getAllowedMenus().contains("events")
                && (from.hasAllScope(from.getAllowedDepotIds()) || from.getAllowedDepotIds().contains(to.getDepotId()));
    }

    @GetMapping("/recipients")
    public ApiResponse<?> recipients() {
        var ctx = sender();
        return ApiResponse.ok(users.findAllActiveUsers().stream().filter(u -> eligible(ctx,u))
                .map(u -> Map.of("code",u.getUserCode(),"name",u.getDisplayName(),
                        "site",Objects.toString(u.getDepotName(),""),"role",Objects.toString(u.getRoleName(),""))).toList());
    }

    @GetMapping("/count")
    public ApiResponse<?> count() {
        return ApiResponse.ok(db.queryForObject("""
                SELECT count(*) FROM collaboration_task WHERE recipient_code=? AND completed_at IS NULL
                """, Long.class,viewer().getUserCode()));
    }

    @GetMapping
    public ApiResponse<?> messages() {
        String me = viewer().getUserCode();
        return ApiResponse.ok(db.queryForList("""
                SELECT t.task_code AS code, t.sender_code AS "senderCode", s.display_name AS sender,
                       r.display_name AS recipient, t.content, t.result, t.created_at AS "createdAt",
                       t.form_batch IS NOT NULL AS "formTask",
                       t.started_at AS "startedAt", t.completed_at AS "completedAt"
                FROM collaboration_task t
                JOIN sys_user_org s ON s.user_code=t.sender_code
                JOIN sys_user_org r ON r.user_code=t.recipient_code
                WHERE t.recipient_code=? OR t.sender_code=?
                ORDER BY t.created_at DESC
                """,me,me));
    }

    public record Send(String recipientCode, String content, String requestId) {}
    public record Handle(String action, String result) {}

    @PostMapping
    @Transactional
    public ApiResponse<?> send(@RequestBody Send request) {
        var ctx = sender();
        String body = requireText(request.content(),"请填写 1 至 2000 字协同内容");
        if (request.requestId()==null || !request.requestId().matches("[a-zA-Z0-9-]{12,64}"))
            throw new BizException(ErrorCode.BAD_REQUEST,"无效的发送请求编号");
        if (users.findByUserCode(request.recipientCode()).filter(u -> eligible(ctx,u)).isEmpty())
            throw new BizException(ErrorCode.BAD_REQUEST,"请选择授权范围内可接收待办的在职同事");
        String code = "MSG-"+UUID.randomUUID();
        int inserted = db.update("""
                INSERT INTO collaboration_task(task_code,sender_code,recipient_code,content,request_id)
                VALUES (?,?,?,?,?) ON CONFLICT (sender_code,request_id) DO NOTHING
                """,code,ctx.getUserCode(),request.recipientCode(),body,request.requestId());
        if (inserted==0) {
            var prior = db.queryForMap("""
                    SELECT task_code,recipient_code,content FROM collaboration_task WHERE sender_code=? AND request_id=?
                    """,ctx.getUserCode(),request.requestId());
            if (!body.equals(prior.get("content")) || !request.recipientCode().equals(prior.get("recipient_code")))
                throw new BizException(ErrorCode.CONFLICT,"此请求已发送，请核对发件记录");
            code = prior.get("task_code").toString();
        } else {
            audit.recordAllowed(ctx,"TASK_SEND","TASK:"+code,"发送协同待办",List.of(),Map.of());
        }
        return ApiResponse.ok(Map.of("code",code));
    }

    @PostMapping("/{code}/handle")
    @Transactional
    public ApiResponse<?> handle(@PathVariable String code, @RequestBody Handle request) {
        var ctx = viewer();
        boolean finish = "COMPLETE".equals(request.action());
        if (!finish && !"START".equals(request.action()))
            throw new BizException(ErrorCode.BAD_REQUEST,"请选择接手或办结");
        int changed = finish ? db.update("""
                UPDATE collaboration_task SET started_at=COALESCE(started_at,NOW()),completed_at=NOW(),result=?
                WHERE task_code=? AND recipient_code=? AND completed_at IS NULL AND form_batch IS NULL
                """,requireText(request.result(),"请填写 1 至 2000 字处置结果"),code,ctx.getUserCode())
            : db.update("""
                UPDATE collaboration_task SET started_at=NOW()
                WHERE task_code=? AND recipient_code=? AND started_at IS NULL AND completed_at IS NULL AND form_batch IS NULL
                """,code,ctx.getUserCode());
        if (changed!=1) throw new BizException(ErrorCode.CONFLICT,"待办不可用或状态已变化，请刷新清单");
        audit.recordAllowed(ctx,finish?"TASK_COMPLETE":"TASK_START","TASK:"+code,
                finish?"办结协同待办":"接手协同待办",List.of(),Map.of());
        return ApiResponse.ok(Map.of("code",code));
    }

    private static String requireText(String value, String message) {
        if (value==null || value.isBlank() || value.length()>2000 || value.indexOf(0)>=0)
            throw new BizException(ErrorCode.BAD_REQUEST,message);
        return value.strip();
    }
}
