package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspace/history")
@RequiredArgsConstructor
public class WorkspaceHistoryController {
    private final WorkspaceService workspace;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    private String owner(String scopeId) {
        var ctx = UserContextHolder.require();
        workspace.requireScope(ctx, scopeId);
        return ctx.getUserCode();
    }

    @GetMapping
    public ApiResponse<?> list(@RequestParam String scopeId) {
        String user = owner(scopeId);
        var projects = db.queryForList("""
                SELECT id, name FROM workspace_project
                WHERE owner_code=? AND scope_id=? ORDER BY created_at DESC
                """, user, scopeId);
        var chats = db.queryForList("""
                SELECT id, name, project_id AS "projectId" FROM workspace_chat
                WHERE owner_code=? AND scope_id=? ORDER BY updated_at DESC
                """, user, scopeId);
        return ApiResponse.ok(Map.of("projects", projects, "chats", chats));
    }

    public record Project(String name) {}
    public record Chat(String name, UUID projectId) {}

    @PostMapping("/projects")
    public ApiResponse<?> create(@RequestParam String scopeId, @RequestBody Project project) {
        String user = owner(scopeId);
        String name = title(project.name(), 60);
        UUID id = UUID.randomUUID();
        try {
            db.update("INSERT INTO workspace_project(id, owner_code, scope_id, name) VALUES (?,?,?,?)",
                    id, user, scopeId, name);
        } catch (DuplicateKeyException e) {
            throw duplicateName();
        }
        return ApiResponse.ok(Map.of("id", id, "name", name));
    }

    @PutMapping("/projects/{id}")
    public ApiResponse<?> rename(@RequestParam String scopeId, @PathVariable UUID id, @RequestBody Project project) {
        String user = owner(scopeId);
        try {
            requireRow(db.update("UPDATE workspace_project SET name=? WHERE id=? AND owner_code=? AND scope_id=?",
                    title(project.name(), 60), id, user, scopeId));
        } catch (DuplicateKeyException e) {
            throw duplicateName();
        }
        return ApiResponse.ok(id);
    }

    @DeleteMapping("/projects/{id}")
    public ApiResponse<?> remove(@RequestParam String scopeId, @PathVariable UUID id) {
        requireRow(db.update("DELETE FROM workspace_project WHERE id=? AND owner_code=? AND scope_id=?",
                id, owner(scopeId), scopeId));
        return ApiResponse.ok(id);
    }

    @PutMapping("/chats/{id}")
    @Transactional
    public ApiResponse<?> edit(@RequestParam String scopeId, @PathVariable UUID id, @RequestBody Chat chat) {
        String user = owner(scopeId);
        checkProject(user, scopeId, chat.projectId());
        requireRow(db.update("""
                UPDATE workspace_chat SET name=?, project_id=? WHERE id=? AND owner_code=? AND scope_id=?
                """, title(chat.name(), 100), chat.projectId(), id, user, scopeId));
        return ApiResponse.ok(id);
    }

    @GetMapping("/chats/{id}")
    public ApiResponse<?> read(@RequestParam String scopeId, @PathVariable UUID id) {
        var turns = db.query("""
                SELECT t.transcript::text FROM workspace_turn t JOIN workspace_chat c ON c.id=t.chat_id
                WHERE c.id=? AND c.owner_code=? AND c.scope_id=? ORDER BY t.position
                """, (rs, i) -> rs.getString(1), id, owner(scopeId), scopeId);
        requireRow(turns.size());
        return ApiResponse.ok(turns.stream().map(this::decode).toList());
    }

    // Only replay text. Live forms, file previews, recipient lists and action tokens stay in the current page.
    public record Transcript(String question, String text, String error, String model, String traceId,
                             String batchId, String chosen, boolean attached, String focusCode) {}
    public record Save(String name, UUID projectId, Transcript turn) {}

    @PutMapping("/chats/{id}/turns/{turnId}")
    @Transactional
    public ApiResponse<?> save(@RequestParam String scopeId, @PathVariable UUID id, @PathVariable UUID turnId,
                               @RequestBody Save request) {
        String user = owner(scopeId);
        var turn = request.turn();
        if (turn == null || turn.question() == null || turn.question().isBlank() || turn.question().length() > 4000)
            throw new BizException(ErrorCode.BAD_REQUEST, "请填写 1 至 4000 字的会话内容");
        String body = json.valueToTree(turn).toString();
        if (body.length() > 200000 || body.contains("\\u0000"))
            throw new BizException(ErrorCode.BAD_REQUEST, "会话内容过长或含无效字符");
        // A concurrent tab may have moved or renamed this chat. Only set metadata on first insert.
        int updated = db.update("""
                UPDATE workspace_chat SET updated_at=now() WHERE id=? AND owner_code=? AND scope_id=?
                """, id, user, scopeId);
        if (updated == 0) {
            checkProject(user, scopeId, request.projectId());
            requireRow(db.update("""
                    INSERT INTO workspace_chat(id, owner_code, scope_id, project_id, name)
                    VALUES (?,?,?,?,?) ON CONFLICT (id) DO UPDATE SET updated_at=now()
                    WHERE workspace_chat.owner_code=excluded.owner_code AND workspace_chat.scope_id=excluded.scope_id
                    """, id, user, scopeId, request.projectId(), title(request.name(), 100)));
        }
        db.update("""
                INSERT INTO workspace_turn(chat_id, turn_id, transcript) VALUES (?,?,?::jsonb)
                ON CONFLICT (chat_id, turn_id) DO UPDATE SET transcript=excluded.transcript
                """, id, turnId, body);
        return ApiResponse.ok(turnId);
    }

    private Transcript decode(String text) {
        try {
            return json.readValue(text, Transcript.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("会话记录读取失败", e);
        }
    }

    private void checkProject(String user, String scope, UUID id) {
        if (id != null && db.queryForList("""
                SELECT id FROM workspace_project WHERE owner_code=? AND scope_id=? AND id=? FOR KEY SHARE
                """, user, scope, id).isEmpty())
            throw new BizException(ErrorCode.NOT_FOUND, "项目不存在，请刷新会话列表");
    }

    private String title(String value, int limit) {
        if (value == null || value.isBlank() || value.strip().length() > limit || value.indexOf(0) >= 0)
            throw new BizException(ErrorCode.BAD_REQUEST, "请输入 1 至 " + limit + " 字的名称");
        return value.strip();
    }

    private void requireRow(int count) {
        if (count == 0) throw new BizException(ErrorCode.NOT_FOUND, "未找到项目或会话");
    }

    private BizException duplicateName() {
        return new BizException(ErrorCode.CONFLICT, "当前数据域已有同名项目");
    }
}
