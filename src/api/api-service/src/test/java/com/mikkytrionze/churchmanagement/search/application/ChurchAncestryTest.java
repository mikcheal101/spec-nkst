package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import org.junit.jupiter.api.Test;

/** Entity fallback branches for {@link ChurchAncestry}. */
class ChurchAncestryTest {

    @Test
    void nullPathIdsBecomeAnEmptyImmutableList() {
        ChurchAncestry ancestry = new ChurchAncestry(null, null, null);

        assertThat(ancestry.pathIds()).isEmpty();
        assertThat(ancestry).isEqualTo(ChurchAncestry.empty());
    }

    @Test
    void nullChurchAndRootChurchHaveNoAncestry() {
        assertThat(ChurchAncestry.fromEntity(null)).isEqualTo(ChurchAncestry.empty());
        assertThat(ChurchAncestry.fromEntity(Church.builder().id(1L).name("ROOT").build()))
                .isEqualTo(ChurchAncestry.empty());
    }

    @Test
    void cyclesStopAtTheFirstRepeatedAncestor() {
        Church root = Church.builder().id(1L).name("ROOT").build();
        Church middle = Church.builder().id(2L).name("MIDDLE").parentChurch(root).build();
        root.setParentChurch(middle);
        Church church = Church.builder().id(3L).name("LEAF").parentChurch(middle).build();

        ChurchAncestry ancestry = ChurchAncestry.fromEntity(church);

        assertThat(ancestry.parentId()).isEqualTo(2L);
        assertThat(ancestry.pathIds()).containsExactly(2L, 1L);
    }

    @Test
    void depthGuardStopsDeepChains() {
        Church current = Church.builder().id(1L).name("ROOT").build();
        for (long id = 2; id <= 70; id++) {
            current = Church.builder().id(id).name("N" + id).parentChurch(current).build();
        }
        Church church = Church.builder().id(71L).name("LEAF").parentChurch(current).build();

        ChurchAncestry ancestry = ChurchAncestry.fromEntity(church);

        assertThat(ancestry.pathIds()).hasSize(64);
        assertThat(ancestry.pathIds()).startsWith(70L, 69L);
    }
}
