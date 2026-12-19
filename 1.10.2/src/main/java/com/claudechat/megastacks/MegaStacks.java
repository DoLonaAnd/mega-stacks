package com.claudechat.megastacks;

import io.netty.buffer.ByteBuf;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;

@Mod(modid = "megastacks", name = "Mega Stacks", version = MegaStacks.VERSION, acceptedMinecraftVersions = "[1.10.2]")
public class MegaStacks {
    public static final String VERSION = "1.0.2";
    public static final int MIN = 1, MAX = 100000;
    static SimpleNetworkWrapper net;
    private static MinecraftServer server;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent e) {
        net = NetworkRegistry.INSTANCE.newSimpleChannel("megastacks");
        net.registerMessage(SyncHandler.class, Sync.class, 0, Side.CLIENT);
        MinecraftForge.EVENT_BUS.register(this);
    }

    // ---------------- saving / syncing ----------------
    private static File file() {
        File root = DimensionManager.getCurrentSaveRootDirectory();
        return root == null ? null : new File(root, "megastacks.txt");
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent e) {
        server = e.getServer();
        Hook.N = Hook.DEFAULT;
        try {
            File f = file();
            if (f != null && f.exists()) Hook.N = clamp(Integer.parseInt(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim()));
        } catch (Throwable t) { Hook.N = Hook.DEFAULT; }
        e.registerServerCommand(new Cmd());
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent e) { server = null; Hook.N = Hook.DEFAULT; }

    static int clamp(int v) { return Math.max(MIN, Math.min(MAX, v)); }

    static void save() {
        try { File f = file(); if (f != null) Files.write(f.toPath(), String.valueOf(Hook.N).getBytes(StandardCharsets.UTF_8)); } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.player instanceof EntityPlayerMP) net.sendTo(new Sync(Hook.N), (EntityPlayerMP) e.player);
    }

    @SubscribeEvent
    public void onClientLeave(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) { if (server == null) Hook.N = Hook.DEFAULT; }

    public static class Sync implements IMessage {
        int n;
        public Sync() {}
        Sync(int n) { this.n = n; }
        @Override public void fromBytes(ByteBuf b) { n = b.readInt(); }
        @Override public void toBytes(ByteBuf b) { b.writeInt(n); }
    }

    public static class SyncHandler implements IMessageHandler<Sync, IMessage> {
        @Override public IMessage onMessage(Sync m, MessageContext ctx) { Hook.N = clamp(m.n); return null; }
    }

    // ---------------- tooltip: exact count for big stacks ----------------
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent e) {
        ItemStack s = e.getItemStack();
        if (s != null && s.field_77994_a >= 1000) e.getToolTip().add("§7個数: §f" + String.format("%,d", s.field_77994_a));
    }

    // ---------------- splitting stacks that are over the current limit ----------------
    /** Simple slot access used for splitting: get / set a slot directly (no insert logic, no shared objects). */
    interface Slots { int size(); ItemStack get(int i); void set(int i, ItemStack s); }

    /**
     * Move the part of every over-limit stack into EMPTY slots of the same inventory, one fresh copy per slot.
     * The item total is checked before and after; nothing is changed if it would not match. Returns {split, stillOver}.
     */
    static int[] fix(Slots inv) {
        int split = 0, over = 0, n = inv.size();
        for (int i = 0; i < n; i++) {
            ItemStack s = inv.get(i);
            if (s == null) continue;
            int max = s.func_77976_d();
            if (max < 1 || s.field_77994_a <= max) continue;
            int total = s.field_77994_a, left = total;
            List<int[]> plan = new ArrayList<int[]>(); // {slot, amount}
            for (int j = 0; j < n && left > max; j++) {
                if (j == i || inv.get(j) != null) continue;
                int put = Math.min(max, left - max);
                plan.add(new int[] { j, put });
                left -= put;
            }
            if (plan.isEmpty()) { over++; continue; }
            int sum = left;
            for (int[] p : plan) sum += p[1];
            if (sum != total) { over++; continue; } // safety: never change the total
            for (int[] p : plan) {
                ItemStack c = s.func_77946_l();
                c.field_77994_a = p[1];
                inv.set(p[0], c);
            }
            ItemStack rest = s.func_77946_l();
            rest.field_77994_a = left;
            inv.set(i, rest);
            split++;
            if (left > max) over++;
        }
        return new int[] { split, over };
    }

    static Slots of(final net.minecraft.inventory.IInventory inv, final int size) {
        return new Slots() {
            public int size() { return size; }
            public ItemStack get(int i) { return inv.func_70301_a(i); }
            public void set(int i, ItemStack s) { inv.func_70299_a(i, s); }
        };
    }

    static Slots of(final net.minecraftforge.items.IItemHandlerModifiable h) {
        return new Slots() {
            public int size() { return h.getSlots(); }
            public ItemStack get(int i) { return h.getStackInSlot(i); }
            public void set(int i, ItemStack s) { h.setStackInSlot(i, s); }
        };
    }

    static int[] fixPlayer(EntityPlayer p) {
        net.minecraft.entity.player.InventoryPlayer inv = p.field_71071_by;
        int[] r = fix(of(inv, 36)); // main inventory + hotbar
        if (r[0] > 0) { inv.func_70296_d(); if (p.field_71070_bA != null) p.field_71070_bA.func_75142_b(); }
        return r;
    }

    static int[] fixWorld(World w) {
        int split = 0, over = 0;
        if (w == null || w.field_147482_g == null) return new int[] { 0, 0 };
        for (TileEntity te : new ArrayList<TileEntity>(w.field_147482_g)) {
            try {
                Slots slots = null;
                if (te instanceof net.minecraft.inventory.IInventory) {
                    net.minecraft.inventory.IInventory ii = (net.minecraft.inventory.IInventory) te;
                    slots = of(ii, ii.func_70302_i_());
                } else if (te != null && te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null)) {
                    IItemHandler h = te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
                    if (h instanceof net.minecraftforge.items.IItemHandlerModifiable) slots = of((net.minecraftforge.items.IItemHandlerModifiable) h);
                }
                if (slots == null || slots.size() < 9) continue; // storage only; machines (furnace etc.) are left alone
                int[] r = fix(slots);
                if (r[0] > 0) te.func_70296_d();
                split += r[0]; over += r[1];
            } catch (Throwable ignored) {}
        }
        return new int[] { split, over };
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.side != Side.SERVER || e.player == null || e.player.field_70173_aa % 20 != 0) return;
        try { fixPlayer(e.player); } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.side != Side.SERVER || e.world == null || e.world.func_82737_E() % 100L != 0L) return;
        fixWorld(e.world); // chests etc. in loaded chunks (also catches chunks loaded later)
    }

    // ---------------- command ----------------
    static class Cmd extends CommandBase {
        @Override public String func_71517_b() { return "megastacks"; }
        @Override public String func_71518_a(ICommandSender s) { return "/megastacks [1スタックの数]"; }
        @Override public int func_82362_a() { return 2; }

        private static void say(ICommandSender s, String t) { s.func_145747_a(new TextComponentString(t)); }

        @Override
        public void func_184881_a(MinecraftServer srv, ICommandSender s, String[] a) throws CommandException {
            if (a.length == 0) {
                say(s, "§6[Mega Stacks] §f1スタック = " + Hook.N + " 個 §7（16個の物は " + Hook.limit(16) + " 個、1個の物は 1 個のまま）");
                return;
            }
            int v;
            try { v = Integer.parseInt(a[0]); } catch (NumberFormatException ex) { throw new CommandException("数値を指定してください: " + func_71518_a(s)); }
            if (v < MIN || v > MAX) throw new CommandException(MIN + "〜" + MAX + " の範囲で指定してください");
            int old = Hook.N;
            Hook.N = v;
            save();
            for (EntityPlayerMP p : players(srv)) net.sendTo(new Sync(v), p);
            say(s, "§6[Mega Stacks] §f1スタックを " + old + " → " + v + " 個に変更しました");
            if (v < old) {
                int split = 0, over = 0;
                for (EntityPlayerMP p : players(srv)) { int[] r = fixPlayer(p); split += r[0]; over += r[1]; }
                for (Integer id : DimensionManager.getIDs()) { int[] r = fixWorld(DimensionManager.getWorld(id)); split += r[0]; over += r[1]; }
                say(s, "§7上限を超えたスタック: 空きへ分けた " + split + " 件、空きがなく残っている " + over + " 件");
                if (over > 0) say(s, "§7残った分は減ることはありません。取り出すと上限ごとに分かれます。");
            }
        }

        @SuppressWarnings("unchecked")
        private static List<EntityPlayerMP> players(MinecraftServer srv) {
            List<EntityPlayerMP> l = new ArrayList<EntityPlayerMP>();
            try { l.addAll(srv.func_184103_al().func_181057_v()); } catch (Throwable ignored) {}
            return l;
        }
    }
}
