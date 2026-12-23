package com.kingtalon23.titans.shape;

import com.kingtalon23.titans.core.TitanSpecies;

import java.util.List;

public abstract class SerpentineShape extends TitanShape {
    public String[] names;
    public int heart;

    public record Jaw(String name, double to, double wide) {}

    SerpentineShape(TitanSpecies kind, TitanSkin skin, long seed, double scale, String cls) {
        super(kind, skin, seed, scale, cls);
    }

    public abstract V[] spine();

    public abstract double back(int i);

    public abstract double longest();

    public abstract List<Jaw> jaws();

    public abstract double broad();

    public abstract double deep();

    public double girth() {
        return 1;
    }

    public double crest() {
        return 12.5;
    }

    @Override
    public int reach() {
        return (int) (0.5 * longest()) + 12;
    }
}
