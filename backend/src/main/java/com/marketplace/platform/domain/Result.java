package com.marketplace.platform.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Explicit success or business failure of a use case (RULE-104, ADR-003).
 *
 * <p>Expected business outcomes use {@link Err}; exceptions remain for infrastructure faults and
 * programming errors.
 *
 * @param <T> success value type
 */
public sealed interface Result<T> permits Result.Ok, Result.Err {

    static <T> Result<T> ok(T value) {
        return new Ok<>(value);
    }

    static <T> Result<T> err(DomainError error) {
        return new Err<>(error);
    }

    static <T> Result<T> err(ErrorCode code, String message) {
        return new Err<>(DomainError.of(code, message));
    }

    boolean isOk();

    Optional<T> successValue();

    Optional<DomainError> failure();

    <R> Result<R> map(Function<? super T, ? extends R> mapper);

    <R> Result<R> flatMap(Function<? super T, ? extends Result<R>> mapper);

    /**
     * Successful outcome.
     *
     * @param value non-null success value
     * @param <T> success value type
     */
    record Ok<T>(T value) implements Result<T> {

        public Ok {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public boolean isOk() {
            return true;
        }

        @Override
        public Optional<T> successValue() {
            return Optional.of(value);
        }

        @Override
        public Optional<DomainError> failure() {
            return Optional.empty();
        }

        @Override
        public <R> Result<R> map(Function<? super T, ? extends R> mapper) {
            Objects.requireNonNull(mapper, "mapper");
            return new Ok<>(mapper.apply(value));
        }

        @Override
        public <R> Result<R> flatMap(Function<? super T, ? extends Result<R>> mapper) {
            Objects.requireNonNull(mapper, "mapper");
            return Objects.requireNonNull(mapper.apply(value), "mapped result");
        }
    }

    /**
     * Predictable business failure.
     *
     * @param error non-null domain error
     * @param <T> success value type that would have been produced
     */
    record Err<T>(DomainError error) implements Result<T> {

        public Err {
            Objects.requireNonNull(error, "error");
        }

        @Override
        public boolean isOk() {
            return false;
        }

        @Override
        public Optional<T> successValue() {
            return Optional.empty();
        }

        @Override
        public Optional<DomainError> failure() {
            return Optional.of(error);
        }

        @Override
        public <R> Result<R> map(Function<? super T, ? extends R> mapper) {
            return new Err<>(error);
        }

        @Override
        public <R> Result<R> flatMap(Function<? super T, ? extends Result<R>> mapper) {
            return new Err<>(error);
        }
    }
}
