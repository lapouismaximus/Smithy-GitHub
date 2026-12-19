package com.immersivesmithing.station;

/** Общее для всех станций (сцен Diegesis). */
public final class Stations {
    private Stations() {}

    /**
     * С какого расстояния открывается станция. Diegesis меряет от глаз до центра блока: глаза на 1,12 выше центра
     * блока на полу, так что 2,3 — это около 2 блоков по полу от станции. Отойти, не закрыв сцену, можно на 1,5 больше.
     */
    public static final double REACH = 2.3;
}
