package io.github.hronosin.miracle.api;

/**
 * {@link Marginalia}, without the illuminated manuscript. Same class underneath:
 * {@code TitleCorner.write(() -> "hi")} is {@code Marginalia.write(() -> "hi")}.
 */
public final class TitleCorner extends Marginalia {

    private TitleCorner() {
        super();
    }
}
