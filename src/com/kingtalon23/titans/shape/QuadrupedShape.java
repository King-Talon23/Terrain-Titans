package com.kingtalon23.titans.shape;

import java.util.List;

public interface QuadrupedShape {
    String[] LEGS = {"leg_l1", "leg_r1", "leg_l2", "leg_r2"};

    TitanShape.V[] bent(String leg);

    TitanShape.V muzzle();

    TitanShape.V hornFront(int side);

    TitanShape.V hornMid(int side);

    List<TitanShape.V> eyes();

    double back();

    double belly();

    double halfL();

    double halfW();

    default String hornPart(int side) {
        return side > 0 ? "horn_l" : "horn_r";
    }

    default List<TitanShape.V> tips(int side) {
        return List.of();
    }

    default String shedWood() {
        return null;
    }

    default boolean grazes() {
        return false;
    }

    default double grazeDown() {
        return 1.2;
    }

    default String sfx(String ram) {
        return ram;
    }

    default String says(String ram) {
        return ram;
    }
}
