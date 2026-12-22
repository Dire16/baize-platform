package com.baize.agent;

import com.baize.events.InboxService.Item;

import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/** Deterministic read-only shortcuts. Leave specific incidents, drafts and survey progress to their own routes. */
enum InboxQuery {
    ALL("我的待办",""), ORDERS("在办工单","orders"), DISPATCH("待派单","dispatch"), REPAIR("维修工单","repair"),
    HANDOVER("交接待办","handover"), MESSAGE("协同消息","message"), FORM("待填表单","form");

    private final String label;
    private final String kind;
    InboxQuery(String label,String kind) { this.label=label; this.kind=kind; }

    private static final Pattern PERSONAL=Pattern.compile(
            "(?:请|麻烦)?(?:帮我|给我|替我|我要|我想|让我|把)?(?:查询|查看|看看|查查|查|列出|列一下|显示|打开|看)?(?:一下|下)?"
            +"(?:我|本人|今天|现在|目前|当前|还有|还|有|哪些|什么|多少|几个|几条|几件|几张|所有|全部|待处理|未完成|未关闭|没办完|在办|分配给我|派给我|收到|需要|要|处理|办理|的){0,12}"
            +"(?:待办(?:事项|任务|清单)?|交接(?:班)?待办|统一待办|(?:维修)?工单|待派单|协同(?:消息|任务)|表单填报|(?:待填(?:报的?|写的?)?|要填的)(?:表单|问卷)|事项|事情|事)"
            +"(?:全部|都|需要|要|还|没|尚未|未|处理|办|做|办理|完成|完|好|的|吗|呢|了|列出来|有哪些|有多少|是什么|给我看看){0,8}");
    static boolean matches(String question) {
        String q=question.replaceAll("[\\s，,。？?！!]","");
        if (q.length()>80) return false;
        if (q.contains("待办")) q=q.replaceFirst("(?:各场站)?(?:还有|有)?哪些需要我关注的问题$|(?:以及|和)?监管关注$","");
        if (!PERSONAL.matcher(q).matches()) return false;
        if (q.contains("待办") || q.contains("待派单") || q.contains("待填") || q.contains("表单") || q.contains("问卷")) return true;
        if (q.contains("工单") || q.contains("协同"))
            return q.contains("我") || q.contains("本人") || q.contains("分配") || q.contains("待处理");
        return q.contains("我") && (q.contains("处理") || q.contains("办") || q.contains("做"));
    }

    static InboxQuery from(String question) {
        if (question.contains("交接")) return HANDOVER;
        if (question.contains("维修工单")) return REPAIR;
        if (question.contains("工单")) return ORDERS;
        if (question.contains("待派单")) return DISPATCH;
        if (question.contains("协同")) return MESSAGE;
        if (question.contains("表单") || question.contains("问卷")) return FORM;
        return ALL;
    }

    boolean includes(Item item) {
        if (this==ORDERS) return REPAIR.includes(item) || DISPATCH.includes(item);
        return this==ALL || (this==HANDOVER ? item.handover() : kind.equals(item.kind()));
    }

    String describe(List<Item> items,List<Item> all,boolean center) {
        String scope=center?"全部授权范围":"当前工作范围";
        if (this==HANDOVER) {
            long repairs=all.stream().filter(REPAIR::includes).count();
            return scope+"内"+(items.isEmpty()?"暂无交接待办。":"有 "+items.size()+" 件交接待办，需补充预计恢复时间。")
                    +(repairs>0 && items.isEmpty()?"另有 "+repairs+" 张在办维修工单，可在「我的待办」查看。":"");
        }
        if (this!=ALL) {
            if(!center && (this==MESSAGE || this==FORM))return "当前账号未开放协同与填报清单。";
            return scope+"内"+(items.isEmpty()?"暂无"+label+"。":"有 "+items.size()+" 件"+label+"。");
        }
        if (items.isEmpty()) return scope+"内当前没有待办事项。";
        var breakdown=new StringJoiner("、");
        for(var group:values()) {
            if(group==ALL || group==ORDERS)continue;
            long count=items.stream().filter(i->group.kind.equals(i.kind())).count();
            if(count>0)breakdown.add(group.label+" "+count+" 件");
        }
        long linked=items.stream().filter(i->i.handover() && !HANDOVER.kind.equals(i.kind())).count();
        return scope+"内当前共 "+items.size()+" 件待办，含此前未办完的事项。"+breakdown+"。"
                +(linked>0?"其中 "+linked+" 件还需补充恢复时间，已合并计数。":"");
    }
}
