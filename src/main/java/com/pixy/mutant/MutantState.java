package com.pixy.mutant;

public enum MutantState {
    NORMAL, TRANSFORMING, MUTATED, ATTACKING, GRABBING, THROWING, REVERTING;

    public static MutantState byOrdinal(int i) {
        MutantState[] v = values();
        return i >= 0 && i < v.length ? v[i] : NORMAL;
    }
}
