package com.baize.events;

import com.baize.audit.AuditLogService;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/** Answer from the inbox, never from business ledger counts or model guesses. */
@Service
@RequiredArgsConstructor
public class FormProgressService {
    private final JdbcTemplate db;
    private final FourDimPermissionGuard guard;
    private final AuditLogService audit;
    private static final Pattern PROGRESS=Pattern.compile(
            "填完|填好了?|填了|填没|填过|提交了|交齐|交完|交了|收齐|回收|完成了|谁.{0,6}(填|交)|还没.{0,5}(填|交)|有没有.{0,5}(填|交)|" +
            "(是否|未|已|几人|多少人|查一下|看看).{0,8}(提交|填写|填报|作答|完成)|(提交|填写|填报|完成|作答).{0,3}(没有|了吗|了没|没了|了么)|" +
            "(填报|填写|提交|完成|作答|问卷|表单).{0,6}(情况|状态|进度|结果|多少|几人|几个|人数|了吗|了没)|多少人.{0,6}(填|提交)");
    public static boolean matches(String question,boolean hasContext){
        if(!PROGRESS.matcher(question).find())return false;
        return hasContext || question.matches("(?s).*(问卷|表单|调查表|登记表|填报|填写|下发|填完|填好了|他们.{0,6}(填|交)|收齐|谁.{0,5}填).*");
    }

    private record Batch(String id,String title,String sent,boolean sender) {
        String subject(){return title.replaceFirst("^(提交|填写|填报|发起)","");}
    }

    public Map<String,Object> status(UserContext ctx,String scopeId,String question,String contextId){
        guard.assertMenuAccess(ctx,"events");
        String user=ctx.getUserCode();
        var batches=db.query("""
            SELECT b.batch_id::text,b.form_snapshot->>'actionName',
                   to_char(b.created_at AT TIME ZONE 'Asia/Shanghai','YYYY-MM-DD HH24:MI'),b.sender_code=?
            FROM form_distribution b
            WHERE b.sender_code=? OR EXISTS (SELECT 1 FROM collaboration_task t
                WHERE t.form_batch=b.batch_id AND t.recipient_code=?)
            ORDER BY b.created_at DESC
            """,(rs,n)->new Batch(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)),user,user,user);
        var candidates=batches.stream().filter(b->question.contains(b.subject())).toList();
        if(candidates.isEmpty()){
            candidates=batches.stream().filter(b->{
                String shortName=b.subject().replaceFirst("(问卷|表单|采集表|登记表|调查表|统计表)$","");
                return shortName.length()>=2 && question.contains(shortName);
            }).toList();
        }
        boolean generic=!question.replaceAll("这份|这个|那份|那张|这张|刚才的|我发的|下发的|发送的|我的|上次的|最新的","")
                .matches("(?s).*[\\p{IsHan}]{2}(问卷|采集表|调查表|登记表).*");
        boolean latest=question.matches(".*(最新|刚刚|最近|刚才|上次).*");
        if(contextId!=null && !latest && (generic || !candidates.isEmpty())){
            var contextual=(candidates.isEmpty()?batches:candidates).stream().filter(b->b.id.equals(contextId)).toList();
            if(!contextual.isEmpty())candidates=contextual;
        }
        if(candidates.isEmpty()){
            boolean personal=question.matches(".*(我自己|我填|我交|我收到|发给我).*");
            var visible=batches.stream().filter(b->personal?!b.sender:b.sender).toList();
            if(generic && !visible.isEmpty() && (latest || visible.size()==1 ||
                    question.matches(".*(他们|大家|同事|这份|这个|上一份|我发的|我下发的).*"))){
                candidates=List.of(visible.get(0));
            }else{
                String names=String.join("」、「",visible.stream().map(Batch::subject).distinct().limit(5).toList());
                return result(ctx,scopeId,null,names.isEmpty()?"没有找到你可查看的填报任务。":
                        "请指明要查哪一份表单。你可以查询「"+names+"」。");
            }
        }
        var owned=candidates.stream().filter(Batch::sender).toList();
        if(!owned.isEmpty()&&!question.matches(".*(发给我|我收到).*"))candidates=owned;
        if(candidates.stream().map(Batch::subject).distinct().count()>1)
            return result(ctx,scopeId,null,"匹配到多份表单，请说出完整表单名称。");
        Batch batch=candidates.get(0);
        String intro="「"+batch.subject()+"」"+batch.sent+" 下发。";
        if(!batch.sender){
            Boolean done=db.queryForObject("""
                SELECT completed_at IS NOT NULL FROM collaboration_task
                WHERE form_batch=?::uuid AND recipient_code=?
                """,Boolean.class,batch.id,user);
            return result(ctx,scopeId,batch.id,intro+(Boolean.TRUE.equals(done)?"你已提交。":"你尚未提交。")+"只有发起人可以查看其他人的提交状态。");
        }
        var rows=db.queryForList("""
                SELECT u.display_name AS name,t.completed_at IS NOT NULL AS done
                FROM collaboration_task t JOIN sys_user_org u ON u.user_code=t.recipient_code
                JOIN form_distribution b ON b.batch_id=t.form_batch
                WHERE b.batch_id=?::uuid AND b.sender_code=? ORDER BY t.recipient_code
                """,batch.id,user);
        var submitted=new ArrayList<String>();
        var pending=new ArrayList<String>();
        for(var row:rows)(Boolean.TRUE.equals(row.get("done"))?submitted:pending).add(row.get("name").toString());
        String reply=intro+"共 "+rows.size()+" 人，已提交 "+submitted.size()+" 人，未提交 "+pending.size()+" 人。";
        if(!submitted.isEmpty())reply+="\n已提交："+names(submitted);
        if(!pending.isEmpty())reply+="\n未提交："+names(pending);
        return result(ctx,scopeId,batch.id,reply);
    }

    private String names(List<String> names){
        return String.join("、",names.stream().limit(20).toList())+(names.size()>20?"等 "+names.size()+" 人":"");
    }

    private Map<String,Object> result(UserContext ctx,String scope,String batch,String reply){
        var meta=Map.of("tool","FORM_STATUS","scopeId",scope,"calls",List.of());
        String trace=audit.recordAllowed(ctx,"QUERY_TRACE","FORM:"+Objects.toString(batch,"LOOKUP"),
                "查询本人相关填报状态",List.of(),meta);
        return Map.of("reply",reply,"traceId",trace,"meta",meta,"draft",Map.of(),"action","","batchId",Objects.toString(batch,""));
    }
}
