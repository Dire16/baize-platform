package com.baize.agent;

import com.baize.agent.WorkspaceCatalog.Action;
import com.baize.agent.WorkspaceCatalog.Field;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** Form values are suggestions until the user confirms. Only accept evidence from user text. */
public class WorkspaceForm {
    public record Pending(String typeCode, String actionCode, Map<String,String> values) {}
    public record Suggestion(Pending pending, String reply, boolean ready) {}
    private static final Pattern DAYS = Pattern.compile("([0-9]{1,5}|[一二两三四五六七八九十]{1,3})\\s*(?:个)?天");
    private static final Pattern MONTH_DAY = Pattern.compile("(?:(\\d{4})[年/-])?(\\d{1,2})[月/-](\\d{1,2})[日号]?");
    private static final Pattern RELATIVE = Pattern.compile("大后天|后天|明天|今天|(?:下下|下|本)(?:周|星期)[一二三四五六日天]");
    public static LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Shanghai")); }

    private static Map<String,LocalDate> calendar(LocalDate today) {
        var dates = new LinkedHashMap<String,LocalDate>();
        dates.put("今天",today);
        dates.put("明天",today.plusDays(1));
        dates.put("后天",today.plusDays(2));
        dates.put("大后天",today.plusDays(3));
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue()-1);
        for (int i=0;i<7;i++) {
            String day = "一二三四五六日".substring(i,i+1);
            dates.put("本周"+day,monday.plusDays(i));
            dates.put("下周"+day,monday.plusDays(i+7));
            dates.put("下下周"+day,monday.plusDays(i+14));
        }
        return dates;
    }

    private static int days(String raw) {
        if ("全天".equals(raw) || "整天".equals(raw) || "半天".equals(raw) || "上午".equals(raw) || "下午".equals(raw)) return 1;
        var match = DAYS.matcher(raw);
        if (!match.matches()) return 0;
        String n = match.group(1).replace('两','二');
        if (n.matches("[0-9]+")) return Integer.parseInt(n);
        String digits = "零一二三四五六七八九";
        if (n.matches("[一二三四五六七八九]?十[一二三四五六七八九]?"))
            return (n.startsWith("十") ? 1 : digits.indexOf(n.charAt(0)))*10 + (n.endsWith("十") ? 0 : digits.indexOf(n.charAt(n.length()-1)));
        return Math.max(0,digits.indexOf(n));
    }

    private static LocalDate date(String raw,LocalDate today) {
        var relative=calendar(today).get(raw.replace("星期","周").replace("周天","周日"));
        if (relative!=null) return relative;
        var md=MONTH_DAY.matcher(raw);
        if (md.matches()) return LocalDate.of(md.group(1)==null?today.getYear():Integer.parseInt(md.group(1)),
                Integer.parseInt(md.group(2)),Integer.parseInt(md.group(3)));
        return LocalDate.parse(raw);
    }

    private static String normalize(Field field,String raw,LocalDate today) {
        if (raw.isBlank() || raw.length()>2000) return "";
        try {
            return switch(field.type()) {
                case "date" -> date(raw,today).toString();
                case "datetime-local" -> LocalDateTime.parse(raw).toString();
                case "number" -> new BigDecimal(raw).toString();
                case "enum" -> field.options().stream().filter(o->o.value().equals(raw) || o.label().equals(raw)
                        || "年假".equals(raw) && "年休假".equals(o.label())).map(WorkspaceCatalog.Option::value).findFirst().orElse("");
                default -> raw;
            };
        } catch (DateTimeException | NumberFormatException e) { return ""; }
    }

    public static Suggestion suggest(String type,Action action,Pending previous,String question,JsonNode route,LocalDate today) {
        var values = new LinkedHashMap<String,String>();
        boolean resume = previous!=null && type.equals(previous.typeCode()) && action.actionCode().equals(previous.actionCode())
                && previous.values()!=null && !route.path("restart").asBoolean();
        var input = route.path("values");
        var edits=new HashSet<String>();
        for (Field f : action.fields()) {
            String raw = input.path(f.name()).asText("").strip();
            String value = resume ? normalize(f,Objects.toString(previous.values().get(f.name()),""),today) : "";
            if (!raw.isBlank() && question.contains(raw)) {
                if ("endDate".equals(f.name()) && raw.matches("周[一二三四五六日天]") && values.containsKey("startDate")) {
                    LocalDate start=LocalDate.parse(values.get("startDate"));
                    int weekday="一二三四五六日".indexOf(raw.replace("天","日").charAt(1))+1;
                    raw=start.plusDays(Math.floorMod(weekday-start.getDayOfWeek().getValue(),7)).toString();
                }
                value=normalize(f,raw,today);
                edits.add(f.name());
            }
            if (!value.isBlank()) values.put(f.name(),value);
        }
        if (action.dateRange()) {
            // Providers may normalize "明天" to an ISO date despite the verbatim extraction contract.
            // Recompute from a single unambiguous user date, never from the model's inferred date.
            var relative=RELATIVE.matcher(question);
            if (!edits.contains("startDate") && !edits.contains("endDate") && relative.find()) {
                var first=relative.group();
                if (!relative.find() && !MONTH_DAY.matcher(question).find()) {
                    values.put("startDate",date(first,today).toString());
                    edits.add("startDate");
                }
            }
            String start=values.get("startDate");
            String raw=route.path("duration").asText("").strip();
            if (!question.contains(raw) || days(raw)==0) raw="";
            if (raw.isEmpty() && edits.contains("period")) raw=input.path("period").asText("");
            if (raw.isEmpty() && !edits.contains("endDate")) {
                var duration=DAYS.matcher(question);
                if (duration.find()) {
                    String token=duration.group();
                    if (!duration.find() && !question.contains(token+"半")) raw=token;
                }
            }
            int length=days(raw);
            if (length==0 && resume && !edits.contains("endDate")) length=days(Objects.toString(previous.values().get("duration"),""));
            if (edits.contains("startDate") && !edits.contains("endDate")) values.remove("endDate");
            // A single date is not evidence of an end date, even if the model repeats it.
            if (start!=null && start.equals(values.get("endDate")) && length==0) values.remove("endDate");
            if (start!=null && LocalDate.parse(start).isBefore(today)) {
                values.remove("startDate");
                start=null;
            }
            if (length>0) {
                values.put("duration",length+"天");
                if (start!=null) values.put("endDate",LocalDate.parse(start).plusDays(length-1).toString());
                if (List.of("上午","下午").contains(raw)) values.put("period","上午".equals(raw)?"AM":"PM");
                else if (!raw.isEmpty() && !edits.contains("period")) {
                    if (raw.equals("半天")) values.remove("period");
                    else values.put("period","FULL");
                }
            }
            if (action.fields().stream().noneMatch(f->"period".equals(f.name()))) values.remove("period");
            if (start!=null && values.containsKey("endDate") && start.compareTo(values.get("endDate"))>0) values.remove("endDate");
        }
        var pending=new Pending(type,action.actionCode(),values);
        for (var f:action.fields()) {
            if (!f.ask() || values.containsKey(f.name())) continue;
            String prompt="请补充"+f.label()+"。";
            if (action.dateRange() && "endDate".equals(f.name())) prompt="从 "+values.get("startDate")+" 开始，预计多长时间？也可以告诉我结束日期。";
            return new Suggestion(pending,prompt,false);
        }
        String dates=action.dateRange() && values.containsKey("startDate") && values.containsKey("endDate")
                ? values.get("startDate")+(Objects.equals(values.get("startDate"),values.get("endDate"))?"":" 至 "+values.get("endDate"))+"。" : "";
        return new Suggestion(pending,dates+"请核对并补充「"+action.actionName()+"」表单，确认后才会提交。",true);
    }

    public static Map<String,Object> validate(Action action,Map<String,String> submitted) {
        var form=new LinkedHashMap<String,Object>();
        var allowed=new HashSet<String>();
        var today=today();
        for (var f:action.fields()) {
            allowed.add(f.name());
            var raw=Objects.toString(submitted.get(f.name()),"").strip();
            if (raw.isBlank() && !f.required()) continue;
            String value=normalize(f,raw,today);
            if (value.isEmpty() || ("date".equals(f.type()) || "enum".equals(f.type())) && !value.equals(raw))
                throw new BizException(ErrorCode.BAD_REQUEST,"请核对"+f.label());
            form.put(f.name(),"number".equals(f.type())?new BigDecimal(value):value);
        }
        if (!allowed.containsAll(submitted.keySet())) throw new BizException(ErrorCode.BAD_REQUEST,"表单字段已变化，请重新发起");
        if (action.dateRange()) {
            var start=Objects.toString(form.get("startDate"),"");
            var end=Objects.toString(form.get("endDate"),"");
            var period=Objects.toString(form.get("period"),"");
            if (start.compareTo(today.toString())<0 || end.compareTo(start)<0)
                throw new BizException(ErrorCode.BAD_REQUEST,"请核对起止日期");
            if (!start.equals(end) && !period.isEmpty() && !"FULL".equals(period))
                throw new BizException(ErrorCode.BAD_REQUEST,"半天申请请选择同一天");
            form.put("dateRange",Map.of("startDate",start,"endDate",end,"period",period));
        }
        return form;
    }
}
