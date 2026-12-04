package com.zimesfield.people.employment.domain;

import com.zimesfield.people.shared.identifier.Ulid;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmploymentInvariantTests {
    private static final Ulid ID = new Ulid("01ARZ3NDEKTSV4RRFFQ69G5FAV");
    private static final LocalDate START = LocalDate.of(2020, 1, 1);

    @Test
    void activeEmploymentRequiresNoEndDate() {
        assertThatCode(() -> new Employment(ID, ID, ID, ID, START, null, EmploymentStatus.ACTIVE))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new Employment(ID, ID, ID, ID, START, START, EmploymentStatus.ACTIVE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void endedEmploymentRequiresAnEndDateOnOrAfterItsStartDate() {
        assertThatCode(() -> new Employment(ID, ID, ID, ID, START, START, EmploymentStatus.ENDED))
                .doesNotThrowAnyException();
        assertThatCode(() -> new Employment(ID, ID, ID, ID, START, START.plusDays(1), EmploymentStatus.ENDED))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new Employment(ID, ID, ID, ID, START, null, EmploymentStatus.ENDED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Employment(ID, ID, ID, ID, START, START.minusDays(1), EmploymentStatus.ENDED))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
