package com.baize.adapter;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.ontology.ConnectorConfigService;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

/** Writes only to an address pinned to this connector's credential by the deployment. */
@Service
@RequiredArgsConstructor
public class WorkspaceConnector {
    private final ConnectorConfigService connectors;
    private final Environment env;
    private final ObjectMapper json;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public record Receipt(String reference,String status) {}
    public record Submission(String connector, String type, String action, String depot, String key, Map<String,Object> form) {}

    public JsonNode check(Submission s,UserContext ctx) {
        return post(s,ctx,true);
    }

    public Receipt submit(Submission s,UserContext ctx) {
        var data=post(s,ctx,false);
        String status=data.path("status").asText("");
        String reference=data.path("externalRefNo").asText("").strip();
        if (!Set.of("ACCEPTED","SUBMITTED","PENDING","APPROVED","COMPLETED").contains(status)
                || reference.isEmpty() || reference.length()>64 || reference.equalsIgnoreCase("null"))
            throw uncertain();
        return new Receipt(reference,status);
    }

    private JsonNode post(Submission s, UserContext ctx, boolean check) {
        if (!s.connector.matches("[A-Z0-9_]{2,64}")) throw unconfigured();
        var config=connectors.getConnectorOrThrow(s.connector);
        if (!"ACTIVE".equals(config.get("status")) || !"BIDIRECTIONAL".equals(config.get("accessMode"))
                || !"REST_API".equals(config.get("protocol")) || !"BEARER_TOKEN".equals(config.get("authType"))
                || !s.type.equals(config.get("boundObjectType"))) throw unconfigured();
        String prefix="BAIZE_"+s.connector;
        String token=env.getProperty(prefix+"_TOKEN","");
        String endpoint=Objects.toString(config.get("writeEndpoint"),"").strip();
        String url=Objects.toString(config.get("baseUrl"),"").replaceAll("/+$","")+endpoint.replaceFirst("^POST\\s+","");
        if (!endpoint.matches("(POST\\s+)?/\\S+") || !url.equals(env.getProperty(prefix+"_WRITE_URL")) || token.isBlank()) throw unconfigured();
        String dest=check?env.getProperty(prefix+"_CHECK_URL",""):url;
        var payload=new LinkedHashMap<String,Object>();
        var mapped=new HashSet<String>();
        for (var mapping : json.valueToTree(config.get("fieldMappings"))) {
            String key=mapping.path("ontoField").asText("");
            String external=mapping.path("externalField").asText("");
            if (!s.form.containsKey(key)) continue;
            if (external.isBlank() || payload.containsKey(external)) throw unconfigured();
            Object value=s.form.get(key);
            switch(mapping.path("transform").asText("direct")) {
                case "direct" -> { }
                case "enum_map" -> {
                    if (mapping.has("values")) {
                        value=mapping.path("values").path(value.toString()).asText("");
                        if (value.equals("")) throw unconfigured();
                    }
                }
                default -> throw unconfigured();
            }
            payload.put(external,value);
            mapped.add(key);
        }
        if (mapped.contains("dateRange")) mapped.addAll(List.of("startDate","endDate","period"));
        if (!mapped.containsAll(s.form.keySet())) throw new BizException(ErrorCode.BAD_REQUEST,"连接器缺少表单字段映射，未提交。请联系管理员。");
        String key=check?"check-"+UUID.randomUUID():s.key;
        var body=Map.of("idempotencyKey",key,"operatorCode",ctx.getUserCode(),"operatorName",ctx.getDisplayName(),
                "depotId",s.depot,"boundObjectType",s.type,"actionCode",s.action,"payload",payload);
        try {
            URI uri=URI.create(dest);
            if (uri.getHost()==null || uri.getUserInfo()!=null || uri.getFragment()!=null ||
                    !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost()))) throw unconfigured();
            long timeout=((Number)config.get("timeoutMs")).longValue();
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(Math.min(30000,timeout)))
                    .header("Content-Type","application/json").header("Authorization","Bearer "+token)
                    .header("Idempotency-Key",key).header("X-Baize-Trace-Id",key)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode()/100!=2) throw check?checkFailed():uncertain();
            JsonNode reply=json.readTree(response.body());
            if (reply==null || !reply.hasNonNull("code")) throw check?checkFailed():uncertain();
            if (!"0".equals(reply.path("code").asText()) || !reply.path("success").asBoolean(true))
                throw new BizException(ErrorCode.RULE_VIOLATION,"外部系统未接受申请，请核对表单或联系管理员。");
            return reply.path("data");
        } catch (IllegalArgumentException ex) {
            throw unconfigured();
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw check?checkFailed():uncertain();
        }
    }

    public static BizException checkFailed() {
        return new BizException(ErrorCode.CONNECTOR_UNAVAILABLE,"未取得外部校验结果，申请尚未提交。");
    }
    private BizException uncertain() {
        return new BizException(ErrorCode.CONNECTOR_UNAVAILABLE,"未取得有效回执，提交结果待核实。请保留此表单并核对外部系统，避免重复申请。");
    }
    private BizException unconfigured() {
        return new BizException(ErrorCode.CONNECTOR_UNAVAILABLE,"外部接口未就绪，申请尚未提交。请联系管理员核对连接器地址、授权和字段映射。");
    }
}
