package com.baize.agent;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Server-side catalog. Only the two explicit views below may cross the HTTP boundary. */
@Service
public class ModelRegistry {
    public record Model(String id, String name, String modelId, List<String> efforts, String defaultEffort, boolean enabled) {}
    public record Provider(String id, String name, String baseUrl, String apiKey, List<Model> models) {
        @Override public String toString(){ return "Provider("+id+")"; }
    }
    public record Catalog(long revision, String defaultId, List<Provider> providers) {}
    public record Target(String baseUrl, String key, String modelId, String name, String effort, String providerId) {
        @Override public String toString(){ return "Target("+modelId+")"; }
    }

    private static final String PREFIX="baize-model-catalog: ";
    private static final String KIMI="https://api.kimi.com/coding/v1";
    private static final Set<String> LEVELS=Set.of("none","minimal","low","medium","high","xhigh","max");
    private static final Pattern ID=Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private final LlmProperties properties;
    private final ObjectMapper json;
    private final Path file;
    private volatile Catalog current;
    private String savedLine;

    public ModelRegistry(LlmProperties properties, ObjectMapper mapper,
                         @Value("${baize.llm.catalog-file:}") String configuredFile) throws IOException {
        this.properties=properties;
        this.json=mapper;
        Path local=Path.of("src/main/resources/application-local.yml");
        if(Files.isDirectory(Path.of("baize-backend/src/main/resources"))) local=Path.of("baize-backend").resolve(local);
        else if(!Files.isDirectory(local.getParent())) local=Path.of("config/application-local.yml");
        this.file=(configuredFile.isBlank()?local:Path.of(configuredFile)).toAbsolutePath().normalize();
        savedLine=findLine(read());
        if(savedLine==null) current=initial();
        else {
            try{current=mapper.readValue(savedLine.substring(PREFIX.length()),Catalog.class);}
            catch(Exception e){throw new IOException("模型配置无法读取，请检查本地配置文件");}
        }
    }

    private Catalog initial(){
        var models=new ArrayList<Model>();
        models.add(new Model("deep","深度模型",properties.getDeepModel(),List.of(),"",true));
        if(!properties.getFastModel().equals(properties.getDeepModel()))
            models.add(new Model("fast","快速模型",properties.getFastModel(),List.of(),"",true));
        return new Catalog(0,"deep",List.of(
                new Provider("original","原有网关",properties.normalizedBaseUrl(),"",List.copyOf(models)),
                new Provider("kimi","Kimi Code",KIMI,"",List.of(
                    new Model("kimi-code","Kimi Code","kimi-for-coding",List.of("low","high","max"),"low",true)))));
    }

    private String credential(Provider provider){
        if(!provider.apiKey().isEmpty())return provider.apiKey();
        if(provider.id().equals("original") && provider.baseUrl().equals(properties.normalizedBaseUrl()))return properties.getApiKey();
        return "";
    }

    public Map<String,Object> adminView(){
        Catalog catalog=current;
        var providers=catalog.providers().stream().map(p->Map.of("id",p.id(),"name",p.name(),"baseUrl",p.baseUrl(),
                "configured",!credential(p).isBlank(),"models",p.models())).toList();
        return Map.of("revision",catalog.revision(),"defaultId",catalog.defaultId(),"providers",providers,"enabled",properties.isEnabled());
    }

    public Map<String,Object> choices(){
        Catalog catalog=current;
        var models=new ArrayList<Map<String,Object>>();
        for(var p:catalog.providers()){
            if(!properties.isEnabled()||credential(p).isBlank())continue;
            for(var m:p.models())if(m.enabled())
                models.add(Map.of("id",m.id(),"name",m.name(),"provider",p.name(),"modelId",m.modelId(),
                        "efforts",m.efforts(),"defaultEffort",m.defaultEffort()));
        }
        return Map.of("revision",catalog.revision(),"defaultId",catalog.defaultId(),"models",models);
    }

    public static String selection(String id,String effort){
        if(id!=null && id.contains(":") || effort!=null && effort.contains(":"))throw bad("无效的模型选择");
        return Objects.toString(id,"").strip()+":"+Objects.toString(effort,"").strip();
    }

    public Target resolve(String choice){
        var catalog=current;
        String[] parts=Objects.toString(choice,"").split(":",-1);
        String selected=parts[0].isBlank()?catalog.defaultId():parts[0];
        if(parts.length>2)throw bad("无效的模型选择");
        for(var p:catalog.providers())for(var m:p.models()){
            if(!m.id().equals(selected))continue;
            if(!m.enabled())throw bad("所选模型已停用，请重新选择");
            String effort=parts.length==2&&!parts[1].isBlank()?parts[1]:m.defaultEffort();
            if(!effort.isEmpty()&&!m.efforts().contains(effort))throw bad("所选模型不支持该思考强度");
            String key=properties.isEnabled()?credential(p):"";
            if(key.isBlank() && !parts[0].isBlank())throw new BizException(ErrorCode.MODEL_UNAVAILABLE,"所选模型尚未配置或服务已关闭");
            return new Target(p.baseUrl(),key,m.modelId(),m.name(),effort,p.id());
        }
        throw bad("所选模型不存在，请刷新模型列表");
    }

    // A URL change must never forward the old secret to the new destination.
    public synchronized Map<String,Object> save(Catalog next){
        if(next.revision()!=current.revision())throw conflict();
        if(next.providers()==null||next.providers().isEmpty()||next.providers().size()>24)throw bad("请配置 1 至 24 个服务");
        var providers=new ArrayList<Provider>();
        var ids=new HashSet<String>();
        var providerIds=new HashSet<String>();
        boolean hasDefault=false;
        for(var p:next.providers()){
            if(p==null||!validId(p.id())||!providerIds.add(p.id()))throw bad("服务标识不正确或重复");
            var old=current.providers().stream().filter(o->o.id().equals(p.id())).findFirst().orElse(null);
            String url=normalize(p.baseUrl());
            boolean same=old!=null && old.baseUrl().equals(url);
            String key=Objects.toString(p.apiKey(),"").strip();
            if(!key.isEmpty() && (!key.matches("[!-~]{1,2048}")||key.contains("${")))throw bad("请检查 API Key 格式");
            if(key.isEmpty()&&same)key=old.apiKey();
            if(key.isEmpty()&&!same)throw bad("新增服务或更换地址时，请重新输入该地址的 API Key");
            if(p.models()==null||p.models().isEmpty()||p.models().size()>60)throw bad("每个服务需配置 1 至 60 个模型");
            var models=new ArrayList<Model>();
            var modelIds=new HashSet<String>();
            for(Model m:p.models()){
                if(m==null||!validId(m.id())||!ids.add(m.id()))throw bad("模型标识不正确或重复");
                String modelId=clean(m.modelId(),150);
                if(!modelId.matches("[A-Za-z0-9_./:@+-]+")||!modelIds.add(modelId))throw bad("请检查模型 ID 是否有效且在同一服务内唯一");
                var options=m.efforts()==null?List.<String>of():m.efforts().stream().distinct().toList();
                String level=Objects.toString(m.defaultEffort(),"");
                if(options.stream().anyMatch(v->v==null||!LEVELS.contains(v))||(!level.isEmpty()&&!options.contains(level)))
                    throw bad("默认思考强度必须在支持的档位中");
                if(url.equals(KIMI)&&modelId.equals("kimi-for-coding")&&!Set.of("low","high","max").containsAll(options))
                    throw bad("当前 Kimi Code 模型仅支持低、高、最大三档");
                if(url.equals(KIMI)&&modelId.equals("kimi-for-coding-highspeed")&&!options.isEmpty())
                    throw bad("该 Kimi 高速模型不支持调节思考强度");
                models.add(new Model(m.id(),clean(m.name(),42),modelId,options,level,m.enabled()));
            }
            var provider=new Provider(p.id(),clean(p.name(),42),url,key,List.copyOf(models));
            providers.add(provider);
            if(!credential(provider).isBlank() && models.stream().anyMatch(m->m.id().equals(next.defaultId())&&m.enabled()))hasDefault=true;
        }
        if(!hasDefault)throw bad("请选择已启用且已配置密钥的默认模型");
        var snapshot=new Catalog(current.revision()+1,next.defaultId(),List.copyOf(providers));
        persist(snapshot);
        current=snapshot;
        return adminView();
    }

    private String normalize(String base){
        String url=clean(base,400).replaceAll("/+$","");
        if(url.equalsIgnoreCase("https://api.kimi.com/coding"))url=KIMI;
        if(url.equals(properties.normalizedBaseUrl()))return url;
        try{
            var uri=URI.create(url);
            if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||
               uri.getQuery()!=null||uri.getFragment()!=null||uri.getHost().equalsIgnoreCase("localhost")||
               uri.getPath().endsWith("/chat/completions")||!uri.normalize().equals(uri))throw new IllegalArgumentException();
        }catch(IllegalArgumentException e){throw bad("请填写 HTTPS Base URL，地址不含凭据、查询参数或 /chat/completions");}
        return url;
    }

    public void checkDestination(Target target){
        if(target.baseUrl().equals(properties.normalizedBaseUrl()))return;
        URI uri=URI.create(normalize(target.baseUrl()));
        try {
            for(var address:InetAddress.getAllByName(uri.getHost())){
                int first=address.getAddress()[0]&255;
                if(address.isAnyLocalAddress()||address.isLoopbackAddress()||address.isSiteLocalAddress()
                        ||address.isLinkLocalAddress()||address.isMulticastAddress()
                        ||(address.getAddress().length==16 && (first&254)==252))
                    throw bad("新增服务需使用公网 HTTPS 地址");
            }
        }catch(java.net.UnknownHostException ex){throw bad("无法解析模型服务地址");}
    }

    private String read() throws IOException{
        return Files.exists(file)?Files.readString(file,StandardCharsets.UTF_8):"";
    }
    private String findLine(String content){
        return content.lines().filter(l->l.startsWith(PREFIX)).findFirst().orElse(null);
    }
    private void persist(Catalog catalog){
        try{
            String content=read();
            if(!Objects.equals(savedLine,findLine(content)))throw conflict();
            String updated=PREFIX+json.writer().without(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT)
                    .writeValueAsString(catalog);
            String output=savedLine==null?content+System.lineSeparator()+updated+System.lineSeparator():content.replace(savedLine,updated);
            Files.createDirectories(file.getParent());
            Path temp=Files.createTempFile(file.getParent(),"model-settings-",".local");
            try{
                Files.writeString(temp,output,StandardCharsets.UTF_8);
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temp); }
            savedLine=updated;
        }catch(IOException e){throw new BizException(ErrorCode.INTERNAL_ERROR,"本地模型配置无法保存，请检查文件权限");}
    }
    private boolean validId(String id){return id!=null&&ID.matcher(id).matches();}
    private String clean(String s,int max){
        if(s==null||s.isBlank()||s.length()>max||s.contains("${")||s.chars().anyMatch(Character::isISOControl))throw bad("请补全有效的服务、地址和模型信息");
        return s.strip();
    }
    private static BizException bad(String message){return new BizException(ErrorCode.BAD_REQUEST,message);}
    private BizException conflict(){return new BizException(ErrorCode.CONFLICT,"模型配置已更新，请重新加载后再保存");}
}
