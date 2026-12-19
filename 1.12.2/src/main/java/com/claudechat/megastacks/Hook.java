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
        if (s != null && t != null && (s.func_190916_E() > Byte.MAX_VALUE || s.func_190916_E() < Byte.MIN_VALUE))
            t.func_74768_a("Count", s.func_190916_E());
    }

    public static void afterRead(ItemStack s, NBTTagCompound t) {
        if (s != null && t != null && t.func_150299_b("Count") == 3) s.func_190920_e(t.func_74762_e("Count")); // setCount also fixes the empty flag
    }

    /**
     * Item count in PacketBuffer item stacks. Counts 0..127 are sent as one byte exactly like vanilla,
     * so ordinary packets keep their vanilla size; larger counts are sent as the marker byte -128 + an int.
     */
    public static io.netty.buffer.ByteBuf writeCount(net.minecraft.network.PacketBuffer b, int c) {
        if (c >= 0 && c <= 127) return b.writeByte(c);
        b.writeByte(-128);
        return b.writeInt(c);
    }

    public static int readCount(net.minecraft.network.PacketBuffer b) {
        byte c = b.readByte();
        return c == -128 ? b.readInt() : c;
    }

    /** Upper bound the server accepts from the creative inventory. */
    public static int creativeMax() { return Math.max(64, N); }

    /** Short count label for the slot overlay; null keeps vanilla behaviour. */
    public static String countText(ItemStack s, String text) {
        if (text != null || s == null || s.func_190916_E() < 10000) return text; // up to 9999 the exact number is shown
        int c = s.func_190916_E();
        if (c < 1000000) return (c / 1000) + "k";
        return (c / 1000000) + "M";
    }
}
