package com.baize.extraction;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Hard constraints come from the request, never from the model's output. */
record FormRequirements(int count, List<String> labels, boolean textBox, boolean singleLine, boolean collection) {
    private static final String NUMBER = "(?:[0-9]{1,5}|[一二两三四五六七八九]?十[一二三四五六七八九]?|[一二两三四五六七八九单])";
    private static final Pattern COUNT = Pattern.compile(
            "(?<![第0-9一二两三四五六七八九十百])("+NUMBER+")(?:个|道|项|条)?"+
            "((?:多行|单行|自由|开放式|文字|文本|输入|填空|填写|意见|反馈|问答|回答|必填|选填|单选|选择|下拉|复选|数字|日期|的){0,4}"+
            "(?:框|栏|字段|表单项|填写项|输入项|问题|题目|题))(?!以上|以下|左右|以内|起)");
    private static final Pattern ITEMS = Pattern.compile("(?:只|仅|总共|一共)(?:需要|需|要)?(?:填报|填写|填|保留|收集|采集|问|设置)?("+NUMBER+")项");
    private static final Pattern SURVEY = Pattern.compile("问卷|意见征集|意见收集|调查表|采集表|信息收集表|下发.{0,12}填|让.{0,6}(员工|同事|大家).{0,6}(填写|填报|上报)");
    private static final Pattern QUOTED = Pattern.compile("[“「\"『]([^”」\"』\\n]+)[”」\"』]");
    private static final Pattern NAMED = Pattern.compile("(?:字段|表单项|题目|问题|填写项|输入项|输入框|文本框|框|题|栏|项)"+
            "(?:[，,\\s]*分别)?(?:为|是|叫做|叫|如下)?[：:]\\s*([^。；;\\n]+)");
    private static final Pattern ONLY = Pattern.compile("(?:只|仅)(?:需要|需|要)?(?:填写|填报|采集|收集|填|问)(?:一下)?[：:]?([^。；;\\n]+)");

    static FormRequirements read(String input) {
        String text=Normalizer.normalize(input,Normalizer.Form.NFKC);
        String compact=text.replaceAll("\\s+","");
        boolean survey=SURVEY.matcher(compact).find();
        var counts=new LinkedHashSet<Integer>();
        boolean box=false, singleLine=false;
        var m=COUNT.matcher(compact);
        while(m.find()){
            String before=compact.substring(Math.max(0,m.start()-10),m.start());
            if(m.group(1).equals("单") && before.matches(".*[表工订清名账]$"))continue;
            if(before.matches(".*(不要|不用|不需要|不能|不止|超过|最多|至少|每|另加|再加|新增|删除|去掉|其中|还有)$"))continue;
            if(m.group(2).equals("问题") && !survey && !before.matches(".*(只|仅|问|留|要|设|共|出|设置|设计|需要)$"))continue;
            counts.add(number(m.group(1)));
            box |= m.group(2).endsWith("框") && !m.group(2).matches(".*(选|下拉|数字|日期).*");
            singleLine |= m.group(2).contains("单行");
        }
        var items=ITEMS.matcher(compact);
        while(items.find())counts.add(number(items.group(1)));
        if(counts.size()>1 || counts.contains(0))
            throw invalid("填写项数量有冲突，请说明最终需要几项");
        int n=counts.isEmpty()?0:counts.iterator().next();
        List<String> labels=explicitLabels(input,n);
        if(n==0)n=labels.size();
        return new FormRequirements(n,labels,box,singleLine,survey);
    }

    private static List<String> explicitLabels(String text,int count) {
        var match=NAMED.matcher(text);
        String body=match.find() && (count>0 || match.group().matches("^(字段|表单项|题目|填写项|输入项).*"))?match.group(1):"";
        if(body.isBlank() && count>0){
            var named=Pattern.compile("(?:框|题|项|栏|问题|字段|题目)[，,\\s]*(?:分别是|分别为|叫做|叫|是|为)\\s*([^。；;\\n]+)").matcher(text);
            if(named.find())body=named.group(1);
        }
        if(body.isBlank() && count==1) {
            var fill=Pattern.compile("(?:框|一项)[，,\\s]*(?:让(?:员工|大家|同事们?)|用来|用于)?(?:填写|填入|输入|填报|写下|写一下)[：:]?([^。；;\\n]+)").matcher(text);
            if(fill.find())body=fill.group(1);
        }
        if(body.isBlank()){
            var only=ONLY.matcher(text);
            if(only.find())body=only.group(1);
        }
        var quotes=QUOTED.matcher(body.isBlank()?text.replaceAll("[“「\"『][^”」\"』\\n]+[”」\"』](?:问卷|表单|调查表)",""):body);
        List<String> quoted=new ArrayList<>();
        while(quotes.find())quoted.add(quotes.group(1).strip());
        if(!quoted.isEmpty() && (count==quoted.size() || count==0 && !body.isBlank()))return List.copyOf(quoted);
        if(body.isBlank() || COUNT.matcher(body).find() || ITEMS.matcher("只"+body).find())return List.of();
        body=body.replaceFirst("[,，](?:不要|不需要|其余|其他|无需|不用|不能|只需|不填|然后|让|发给|下发|全部|均为|都是).*","").strip();
        if(body.isEmpty() || body.matches(".*(必填|选填|自动|例如|比如|包括|等信息|即可|就行).*"))return List.of();
        if(count==1)return List.of(body);
        var parts=Arrays.stream(body.split("[、,，]|以及|和|与")).map(String::strip).toList();
        if(parts.stream().anyMatch(String::isEmpty))return List.of();
        if(count>0 && count!=parts.size()){
            if(parts.size()>1)throw invalid("指定的题数和列出的题目数量不一致");
            return List.of();
        }
        return parts;
    }

    private static int number(String raw) {
        if(raw.matches("[0-9]+"))return Integer.parseInt(raw);
        String cn=raw.replace('两','二').replace('单','一');
        String digits="零一二三四五六七八九";
        if(!cn.contains("十"))return digits.indexOf(cn);
        return (cn.startsWith("十")?1:digits.indexOf(cn.charAt(0)))*10+
                (cn.endsWith("十")?0:digits.indexOf(cn.charAt(cn.length()-1)));
    }

    boolean constrained(){return count>0 || collection;}

    String prompt(){
        if(!constrained())return "";
        return "\n【用户指定的表单要求】仅生成一张表单，禁止从本体或示例补充输入项。"+
                (count>0?"员工可见的填写项必须恰好为 "+count+" 项，选填也计入。":"")+
                (labels.isEmpty()?"":"逐字使用以下题目，顺序不变："+String.join("、",labels)+"。")+
                (singleLine?"使用单行文本输入。":textBox?"指定的输入框使用文本输入，多个话题合在同一框时不能拆开。":"")+
                (collection?"使用 HOSTED_LEDGER 和 collectionOnly=true。":"")+
                "只校验表单中实际存在的字段，禁止引用事件或无关规则。若没有额外规则，spelExpression 写 false。\n";
    }

    static BizException invalid(String reason){
        return new BizException(ErrorCode.BAD_REQUEST,reason+"，未保存或发布不符合要求的表单");
    }
}
