package com.zimesfield.people.shared.identifier;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class UlidTests {

    private final UlidGenerator generator = new UlidGenerator();

    @Test
    void generatedIdsAreCanonicalAndDistinct() {
        Ulid first = generator.next();
        Ulid second = generator.next();

        assertThat(first.value()).matches("^[0-7][0-9A-HJKMNP-TV-Z]{25}$");
        assertThat(second.value()).matches("^[0-7][0-9A-HJKMNP-TV-Z]{25}$");
        assertThat(second).isNotEqualTo(first);
    }

    @Test
    void rejectsNonCanonicalValues() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Ulid("not-a-ulid"));
    }
}
