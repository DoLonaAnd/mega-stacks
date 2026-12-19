package com.claudechat.megastacks;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Called from patched vanilla code. Keep it small and free of side effects. */
public final class Hook {
    public static final int DEFAULT = 1280;
    /** Size of a normal (64) stack. Items of 16 get N/4, items of 1 stay 1. */
    public static volatile int N = DEFAULT;

    /** Scale a vanilla-range limit (2..64). 1 stays 1; values above 64 are left alone (already scaled / custom). */
    public static int limit(int v) {
        if (v <= 1 || v > 64) return v;
        long r = (long) v * N / 64L;
        return (int) Math.max(1L, Math.min(r, 1_000_000_000L));
    }

    public static void afterWrite(ItemStack s, NBTTagCompound t) {
        if (s != null && t != null && (s.field_77994_a > Byte.MAX_VALUE || s.field_77994_a < Byte.MIN_VALUE))
            t.func_74768_a("Count", s.field_77994_a);
    }

    public static void afterRead(ItemStack s, NBTTagCompound t) {
        if (s != null && t != null && t.func_150299_b("Count") == 3) s.field_77994_a = t.func_74762_e("Count");
    }

    /** Upper bound the server accepts from the creative inventory. */
    public static int creativeMax() { return Math.max(64, N); }

    /** Short count label for the slot overlay; null keeps vanilla behaviour. */
    public static String countText(ItemStack s, String text) {
        if (text != null || s == null || s.field_77994_a < 10000) return text; // up to 9999 the exact number is shown
        int c = s.field_77994_a;
        if (c < 1000000) return (c / 1000) + "k";
        return (c / 1000000) + "M";
    }
}
