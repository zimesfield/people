package com.zimesfield.people.people.domain;

import com.zimesfield.people.shared.identifier.Ulid;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PersonInvariantTests {
    private static final Ulid ID = new Ulid("01ARZ3NDEKTSV4RRFFQ69G5FAV");

    @Test
    void namesMustBePresentAndWithinSchemaBounds() {
        assertThatThrownBy(() -> new Person(ID, ID, " ", "Name", null, null, PersonStatus.ACTIVE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Person(ID, ID, "A".repeat(101), "Name", null, null, PersonStatus.ACTIVE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void phoneMustUseTheSupportedInternationalFormat() {
        assertThatThrownBy(() -> new Person(ID, ID, "First", "Last", null, "08012345678", PersonStatus.ACTIVE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
