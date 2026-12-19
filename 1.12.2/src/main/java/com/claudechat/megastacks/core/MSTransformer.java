package com.claudechat.megastacks.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * - every getInventoryStackLimit(), IItemHandler.getSlotLimit(int) and ItemStack.getMaxStackSize(): result goes through Hook.limit
 * - ItemStack NBT: counts above a byte are saved / read as an int "Count"
 * - PacketBuffer / Forge PacketUtil item stacks: counts over 127 sent as marker byte + int (vanilla size otherwise)
 * - RenderItem: short count text (12k) for big stacks
 * - NetHandlerPlayServer creative inventory, /give, /replaceitem: accept counts above 64
 */
public class MSTransformer implements IClassTransformer {
    private static final String HOOK = "com/claudechat/megastacks/Hook";
    private static final byte[] INV_LIMIT = "func_70297_j_".getBytes();
    private static final byte[] SLOT_LIMIT = "getSlotLimit".getBytes();

    private static boolean contains(byte[] b, byte[] p) {
        outer:
        for (int i = 0; i <= b.length - p.length; i++) {
            for (int j = 0; j < p.length; j++) if (b[i + j] != p[j]) continue outer;
            return true;
        }
        return false;
    }

    @Override
    public byte[] transform(String name, String tName, byte[] bytes) {
        if (bytes == null || tName == null || tName.startsWith("com.claudechat.megastacks")) return bytes;
        boolean stack = "net.minecraft.item.ItemStack".equals(tName);
        boolean buf = "net.minecraft.network.PacketBuffer".equals(tName);
        boolean render = "net.minecraft.client.renderer.RenderItem".equals(tName);
        boolean play = "net.minecraft.network.NetHandlerPlayServer".equals(tName);
        boolean give = "net.minecraft.command.CommandGive".equals(tName) || "net.minecraft.command.CommandReplaceItem".equals(tName);
        // Forge 1.12.2 sends client -> server item stacks (CPacketClickWindow, creative) through PacketUtil
        boolean pu = "net.minecraftforge.common.util.PacketUtil".equals(tName);
        boolean inv = contains(bytes, INV_LIMIT) || contains(bytes, SLOT_LIMIT);
        if (!stack && !buf && !render && !play && !give && !pu && !inv) return bytes;
        try {
            ClassNode cn = new ClassNode();
            new ClassReader(bytes).accept(cn, 0);
            int n = 0;
            for (MethodNode m : cn.methods) {
                if ((m.access & Opcodes.ACC_ABSTRACT) != 0 || m.instructions == null || m.instructions.size() == 0) continue;
                if (("func_70297_j_".equals(m.name) && "()I".equals(m.desc)) || (stack && "func_77976_d".equals(m.name) && "()I".equals(m.desc))
                        || ("getSlotLimit".equals(m.name) && "(I)I".equals(m.desc))) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in.getOpcode() == Opcodes.IRETURN) { m.instructions.insertBefore(in, call("limit", "(I)I")); n++; }
                } else if (stack && "func_77955_b".equals(m.name)) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in.getOpcode() == Opcodes.ARETURN) {
                            m.instructions.insertBefore(in, new VarInsnNode(Opcodes.ALOAD, 0));
                            m.instructions.insertBefore(in, new VarInsnNode(Opcodes.ALOAD, 1));
                            m.instructions.insertBefore(in, call("afterWrite", "(Lnet/minecraft/item/ItemStack;Lnet/minecraft/nbt/NBTTagCompound;)V"));
                            n++;
                        }
                } else if (stack && "<init>".equals(m.name) && "(Lnet/minecraft/nbt/NBTTagCompound;)V".equals(m.desc)) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in.getOpcode() == Opcodes.RETURN) {
                            m.instructions.insertBefore(in, new VarInsnNode(Opcodes.ALOAD, 0));
                            m.instructions.insertBefore(in, new VarInsnNode(Opcodes.ALOAD, 1));
                            m.instructions.insertBefore(in, call("afterRead", "(Lnet/minecraft/item/ItemStack;Lnet/minecraft/nbt/NBTTagCompound;)V"));
                            n++;
                        }
                } else if (pu && "writeItemStackFromClientToServer".equals(m.name)) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in instanceof MethodInsnNode && "writeByte".equals(((MethodInsnNode) in).name)) {
                            m.instructions.set(in, call("writeCount", "(Lnet/minecraft/network/PacketBuffer;I)Lio/netty/buffer/ByteBuf;")); n++; break;
                        }
                } else if (buf && "func_150788_a".equals(m.name)) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in instanceof MethodInsnNode && "writeByte".equals(((MethodInsnNode) in).name)) {
                            m.instructions.set(in, call("writeCount", "(Lnet/minecraft/network/PacketBuffer;I)Lio/netty/buffer/ByteBuf;")); n++; break;
                        }
                } else if (buf && "func_150791_c".equals(m.name)) {
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in instanceof MethodInsnNode && "readByte".equals(((MethodInsnNode) in).name)) {
                            m.instructions.set(in, call("readCount", "(Lnet/minecraft/network/PacketBuffer;)I")); n++; break;
                        }
                } else if (give && "func_184881_a".equals(m.name)) {
                    // /give and /replaceitem: count limited to 1..Item.getItemStackLimit() -> scaled limit
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in instanceof MethodInsnNode && "func_77639_j".equals(((MethodInsnNode) in).name) && "()I".equals(((MethodInsnNode) in).desc)) {
                            m.instructions.insert(in, call("limit", "(I)I")); n++;
                        }
                } else if (play && "func_147344_a".equals(m.name)) {
                    // creative inventory: vanilla rejects stacks over 64 (the item is lost) -> use the real limit
                    for (AbstractInsnNode in : m.instructions.toArray())
                        if (in.getOpcode() == Opcodes.BIPUSH && ((IntInsnNode) in).operand == 64) { m.instructions.set(in, call("creativeMax", "()I")); n++; }
                } else if (render && "func_180453_a".equals(m.name)) {
                    AbstractInsnNode first = m.instructions.toArray()[0];
                    m.instructions.insertBefore(first, new VarInsnNode(Opcodes.ALOAD, 2));
                    m.instructions.insertBefore(first, new VarInsnNode(Opcodes.ALOAD, 5));
                    m.instructions.insertBefore(first, call("countText", "(Lnet/minecraft/item/ItemStack;Ljava/lang/String;)Ljava/lang/String;"));
                    m.instructions.insertBefore(first, new VarInsnNode(Opcodes.ASTORE, 5));
                    n++;
                }
            }
            if (n == 0) return bytes;
            if (stack || buf || render || play || give || pu) System.out.println("[Mega Stacks] patched " + tName + " (" + n + ")");
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cn.accept(cw);
            return cw.toByteArray();
        } catch (Throwable t) {
            System.out.println("[Mega Stacks] could not patch " + tName + ": " + t);
            return bytes;
        }
    }

    private static MethodInsnNode call(String name, String desc) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, name, desc, false);
    }
}
