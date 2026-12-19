package com.immersivesmithing.block.entity;

/**
 * Блок, на котором копится мусор и который подметают веником (окалина на наковальне). Когда мусора много
 * ({@link #isDirty}), работать на блоке нельзя, пока его не подметут.
 */
public interface Sweepable {
    /** Сколько кусочков мусора лежит. */
    int getDebris();

    /** С какого количества мусора работать нельзя. */
    int dirtyAt();

    /** Смести до count кусочков; возвращает, сколько осталось. */
    int sweep(int count);

    default boolean isDirty() {
        return getDebris() >= dirtyAt();
    }
}
