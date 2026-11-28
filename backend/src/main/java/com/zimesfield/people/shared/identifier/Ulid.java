package com.zimesfield.people.shared.identifier;

import java.util.Objects;
import java.util.regex.Pattern;

/** Canonical uppercase Crockford-base32 ULID used by People persistence boundaries. */
public record Ulid(String value) implements Comparable<Ulid> {

    private static final Pattern CANONICAL = Pattern.compile("^[0-7][0-9A-HJKMNP-TV-Z]{25}$");

    public Ulid {
        Objects.requireNonNull(value, "value");
        if (!CANONICAL.matcher(value).matches()) {
            throw new IllegalArgumentException("ULID must be a canonical 26-character uppercase value");
        }
    }

    @Override
    public int compareTo(Ulid other) {
        return value.compareTo(other.value);
    }

    @Override
    public String toString() {
        return value;
    }
}
