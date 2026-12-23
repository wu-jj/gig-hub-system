package com.scxd.gig.debug.service;

import com.scxd.gig.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 覆盖五项勾选的全部组合，防止按勾选数量误判。 */
class DebugPreparationTest {

    private static final List<String> ITEMS = List.of("机台清扫", "机台可作业", "刀具", "夹具", "其他物品");

    static IntStream combinations() {
        return IntStream.range(0, 1 << ITEMS.size());
    }

    @ParameterizedTest(name = "勾选组合 {0}")
    @MethodSource("combinations")
    @DisplayName("四项必备条件缺一不可，只有其他物品可以不勾")
    void checksEveryCombination(int mask) {
        List<String> selected = IntStream.range(0, ITEMS.size())
                .filter(index -> (mask & (1 << index)) != 0)
                .mapToObj(ITEMS::get)
                .toList();

        if (mask == 15 || mask == 31) {
            assertThat(DebugPreparation.confirmed(selected)).isEqualTo(String.join(",", selected));
        } else {
            assertThatThrownBy(() -> DebugPreparation.confirmed(selected))
                    .isInstanceOf(ServiceException.class).hasMessageContaining("必备项目");
        }
    }

    @Test
    @DisplayName("旧版项目名称可识别，重复勾选不会补齐缺项，自定义文字不能代替确认")
    void normalizesOldLabelsWithoutCountingDuplicates() {
        assertThat(DebugPreparation.confirmed(List.of(" 夹具 ", "刀具", "机台可作业条件", "其他调试物品", "机台清扫")))
                .isEqualTo("机台清扫,机台可作业,刀具,夹具,其他物品");
        assertThatThrownBy(() -> DebugPreparation.confirmed(List.of("机台清扫", "机台可作业", "机台可作业条件", "夹具", "其他物品")))
                .isInstanceOf(ServiceException.class).hasMessageContaining("刀具");
        assertThatThrownBy(() -> DebugPreparation.confirmed(List.of("全部就绪")))
                .isInstanceOf(ServiceException.class).hasMessageContaining("准备项目无效");
    }
}
