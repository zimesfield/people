package com.zimesfield.people.shared.identifier;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Arrays;

/** Generates canonical ULIDs from a 48-bit millisecond timestamp and 80 random bits. */
public final class UlidGenerator {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final BigInteger RADIX = BigInteger.valueOf(32);
    private final Clock clock;
    private final SecureRandom random;

    public UlidGenerator() {
        this(Clock.systemUTC(), new SecureRandom());
    }

    UlidGenerator(Clock clock, SecureRandom random) {
        this.clock = clock;
        this.random = random;
    }

    public Ulid next() {
        long timestamp = clock.millis();
        if (timestamp < 0 || timestamp > 0xFFFFFFFFFFFFL) {
            throw new IllegalStateException("Clock value is outside the ULID timestamp range");
        }

        byte[] bytes = new byte[16];
        for (int index = 5; index >= 0; index--) {
            bytes[index] = (byte) timestamp;
            timestamp >>>= 8;
        }
        byte[] entropy = new byte[10];
        random.nextBytes(entropy);
        System.arraycopy(entropy, 0, bytes, 6, entropy.length);

        BigInteger number = new BigInteger(1, bytes);
        char[] encoded = new char[26];
        for (int index = encoded.length - 1; index >= 0; index--) {
            BigInteger[] division = number.divideAndRemainder(RADIX);
            encoded[index] = ALPHABET[division[1].intValue()];
            number = division[0];
        }
        Arrays.fill(entropy, (byte) 0);
        return new Ulid(new String(encoded));
    }
}
