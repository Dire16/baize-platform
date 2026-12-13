package com.baize.agent;

import com.baize.agent.WorkspaceCatalog.*;
import com.baize.common.BizException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

class WorkspaceFormTest {
    private final ObjectMapper json=new ObjectMapper();
    private final LocalDate today=LocalDate.of(2026,12,13);
    private final Action range=new Action("RESERVE","预约场地","",List.of(),true,List.of(
            new Field("startDate","开始日期","date",true,true,List.of()),
            new Field("endDate","结束日期","date",true,true,List.of())
    ),"HOSTED_LEDGER","",List.of());

    @Test void durationCanComeFirstAndDateCanChange() {
        var first=WorkspaceForm.suggest("Room",range,null,"先定两天",json.valueToTree(Map.of("duration","两天")),today);
        assertThat(first.ready()).isFalse();
        var second=WorkspaceForm.suggest("Room",range,first.pending(),"明天开始",
                json.valueToTree(Map.of("values",Map.of("startDate","2026-12-14"))),today);
        assertThat(second.ready()).isTrue();
        assertThat(second.pending().values()).containsEntry("startDate","2026-12-14").containsEntry("endDate","2026-12-15");
        var revised=WorkspaceForm.suggest("Room",range,second.pending(),"改为后天开始",
                json.valueToTree(Map.of("values",Map.of("startDate","后天"))),today);
        assertThat(revised.pending().values()).containsEntry("startDate","2026-12-15").containsEntry("endDate","2026-12-16");
        var changedEnd=WorkspaceForm.suggest("Room",range,revised.pending(),"结束日期改成12月18号",
                json.valueToTree(Map.of("values",Map.of("endDate","12月18号"))),today);
        assertThat(changedEnd.pending().values()).containsEntry("endDate","2026-12-18").doesNotContainKey("duration");
    }

    @Test void anUnrelatedFormCannotReuseDatesAndRestartClearsTheDraft() {
        var first=WorkspaceForm.suggest("Room",range,null,"下周三到周五",
                json.valueToTree(Map.of("values",Map.of("startDate","下周三","endDate","周五"))),today);
        assertThat(first.pending().values()).containsEntry("startDate","2026-12-16").containsEntry("endDate","2026-12-18");
        assertThat(WorkspaceForm.suggest("Trip",range,first.pending(),"另办出差",json.createObjectNode(),today)
                .pending().values()).isEmpty();
        assertThat(WorkspaceForm.suggest("Room",range,first.pending(),"重新预约",json.createObjectNode().put("restart",true),today)
                .pending().values()).isEmpty();
    }

    @Test void newFormUsesItsConfiguredQuestionsAndOptions() {
        var action=new Action("BUY","领用","",List.of(),false,List.of(
                new Field("item","物品名称","text",true,true,List.of()),
                new Field("size","规格","enum",true,false,List.of(new Option("M","中号")))
        ),"HOSTED_LEDGER","",List.of());
        var ask=WorkspaceForm.suggest("Stock",action,null,"我要领东西",json.createObjectNode(),today);
        assertThat(ask.reply()).contains("物品名称");
        var form=WorkspaceForm.suggest("Stock",action,ask.pending(),"中号的手套",
                json.valueToTree(Map.of("values",Map.of("item","手套","size","中号","untrusted","中号"))),today);
        assertThat(form.ready()).isTrue();
        assertThat(form.pending().values()).containsOnly(entry("item","手套"),entry("size","M"));
        assertThatThrownBy(()->WorkspaceForm.validate(action,Map.of("item","手套","size","XXL"))).isInstanceOf(BizException.class);
    }
}
