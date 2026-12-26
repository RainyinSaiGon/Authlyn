package com.authlyn.modules.identity.domain;

import java.util.Arrays;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** How a user proved who they are when a session started. */
public enum SignInMethod {
    PASSWORD("pwd"),
    /** Through Google or GitHub. */
    FEDERATED("fed");

    private final String value;

    SignInMethod(String value) {
        this.value = value;
    }

    /** The value used in the database and in the {@code amr} claim of tokens. */
    public String value() {
        return value;
    }

    @Converter(autoApply = true)
    public static class SignInMethodConverter implements AttributeConverter<SignInMethod, String> {

        @Override
        public String convertToDatabaseColumn(SignInMethod method) {
            return method == null ? null : method.value();
        }

        @Override
        public SignInMethod convertToEntityAttribute(String value) {
            return value == null ? null : Arrays.stream(values())
                    .filter(method -> method.value.equals(value)).findFirst().orElseThrow();
        }
    }
}
