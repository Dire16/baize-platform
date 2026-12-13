package com.baize.agent;

import com.baize.common.BizException;
import com.baize.agent.ModelRegistry.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.FileSystemResource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.*;

class ModelRegistryTest {
    @TempDir Path dir;
    private final ObjectMapper mapper=new ObjectMapper();
    private final LlmProperties config=new LlmProperties();
    private final Model primary=new Model("small","快速分析","model-alpha",List.of(),"",true);
    private final Model other=new Model("large","精细分析","model-beta",List.of("low","high"),"low",true);

    private ModelRegistry registry() throws Exception {
        return new ModelRegistry(config,mapper,dir.resolve("application-local.yml").toString());
    }
    private Catalog catalog(long revision,String url,String key){
        return new Catalog(revision,"large",List.of(new Provider("custom","测试服务",url,key,List.of(primary,other))));
    }

    @Test void roundTripAndRedaction() throws Exception {
        var path=dir.resolve("application-local.yml");
        Files.writeString(path,"# original\nspring:\n  application:\n    name: before\n");
        var first=registry();
        var saved=first.save(catalog(0,"https://api.kimi.com/coding/","dummy-credential"));
        assertThat(mapper.writeValueAsString(saved)).doesNotContain("dummy-credential","apiKey");
        var second=registry();
        assertThat(second.resolve("").baseUrl()).isEqualTo("https://api.kimi.com/coding/v1");
        assertThat(second.resolve("").effort()).isEqualTo("low");
        assertThat(second.resolve("large:high").key()).isEqualTo("dummy-credential");
        assertThat(mapper.writeValueAsString(second.choices())).doesNotContain("dummy-credential","apiKey","baseUrl");
        second.save(catalog(1,"https://api.kimi.com/coding/v1",""));
        assertThat(registry().resolve("small").key()).isEqualTo("dummy-credential");
        assertThat(Files.readString(path)).startsWith("# original").containsOnlyOnce("baize-model-catalog:");
        var yaml=new YamlPropertySourceLoader().load("local",new FileSystemResource(path));
        assertThat(yaml.get(0).getProperty("spring.application.name")).isEqualTo("before");
        assertThatThrownBy(()->first.save(catalog(1,"https://api.kimi.com/coding/v1",""))).isInstanceOf(BizException.class);
    }

    @Test void noRedirectOrUnknownSelection() throws Exception{
        var r=registry();
        r.save(catalog(0,"https://example.org/v1","dummy-credential"));
        assertThatThrownBy(()->r.save(catalog(1,"https://other.example.org/v1",""))).isInstanceOf(BizException.class);
        assertThatThrownBy(()->r.save(catalog(1,"https://user@example.org/v1","new"))).isInstanceOf(BizException.class);
        assertThatThrownBy(()->r.resolve("small:high")).isInstanceOf(BizException.class);
        assertThatThrownBy(()->r.resolve("bogus")).isInstanceOf(BizException.class);
        assertThatThrownBy(()->r.resolve("large:max")).isInstanceOf(BizException.class);
        assertThatThrownBy(()->r.checkDestination(new Target("https://127.0.0.1","dummy","m","m","","p"))).isInstanceOf(BizException.class);
    }

    @Test void actualHttpPayloadFollowsSelectionForStreamAndDecision() throws Exception{
        var queue=new LinkedBlockingQueue<JsonNode>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange->{
            var payload=mapper.readTree(exchange.getRequestBody());
            boolean auth="Bearer dummy-credential".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            queue.add(payload);
            var content=payload.path("stream").asBoolean()
                    ?"data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n"
                    :"{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}";
            byte[] bytes=content.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(auth?200:401,bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try{
            config.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v1");
            var registry=registry();
            registry.save(catalog(0,config.getBaseUrl(),"dummy-credential"));
            var client=new OpenAiCompatibleLlmClient(config,mapper,registry);
            assertThat(client.chatForDecision(registry.resolve("large:high"),"test").content()).isEqualTo("OK");
            var first=queue.remove();
            assertThat(first.path("model").asText()).isEqualTo("model-beta");
            assertThat(first.path("reasoning_effort").asText()).isEqualTo("high");
            assertThat(client.chatForExtractionStream("small",null,"test",null,null).content()).isEqualTo("OK");
            var stream=queue.remove();
            assertThat(stream.path("model").asText()).isEqualTo("model-alpha");
            assertThat(stream.has("reasoning_effort")).isFalse();
            assertThat(client.chatForExtraction("large:low",null,"test").success()).isTrue();
            assertThat(queue.remove().path("reasoning_effort").asText()).isEqualTo("low");
        }finally{server.stop(0);}
    }
}
