package com.claudechat.megastacks;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

@Mod(modid = "megastacks", name = "Mega Stacks", version = MegaStacks.VERSION, acceptedMinecraftVersions = "[1.7.10]")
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
        FMLCommonHandler.instance().bus().register(new FmlEvents());
    }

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

    /** Exact count in the tooltip for big stacks. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent e) {
        ItemStack s = e.itemStack;
        if (s != null && s.field_77994_a >= 1000) e.toolTip.add("§7個数: §f" + String.format("%,d", s.field_77994_a));
    }

    /** FML-bus events (ticks, login, disconnect). */
    public static class FmlEvents {
        @SubscribeEvent
        public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
            if (e.player instanceof EntityPlayerMP) net.sendTo(new Sync(Hook.N), (EntityPlayerMP) e.player);
        }

        @SubscribeEvent
        public void onClientLeave(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) { if (server == null) Hook.N = Hook.DEFAULT; }

        @SubscribeEvent
        public void onPlayerTick(TickEvent.PlayerTickEvent e) {
            if (e.phase != TickEvent.Phase.END || e.side != Side.SERVER || e.player == null || e.player.field_70173_aa % 20 != 0) return;
            try { fixPlayer(e.player); } catch (Throwable ignored) {}
        }

        @SubscribeEvent
        public void onWorldTick(TickEvent.WorldTickEvent e) {
            if (e.phase != TickEvent.Phase.END || e.side != Side.SERVER || e.world == null || e.world.func_82737_E() % 100L != 0L) return;
            fixWorld(e.world);
        }
    }

    // ---------------- splitting stacks that are over the current limit ----------------
    /**
     * Move the part of every over-limit stack into EMPTY slots of the same inventory, one fresh copy per slot.
     * The item total is checked; nothing is changed if it would not match. Returns {split, stillOver}.
     */
    static int[] fix(IInventory inv, int n) {
        int split = 0, over = 0;
        for (int i = 0; i < n; i++) {
            ItemStack s = inv.func_70301_a(i);
            if (s == null) continue;
            int max = s.func_77976_d();
            if (max < 1 || s.field_77994_a <= max) continue;
            int total = s.field_77994_a, left = total;
            List<int[]> plan = new ArrayList<int[]>();
            for (int j = 0; j < n && left > max; j++) {
                if (j == i || inv.func_70301_a(j) != null) continue;
                int put = Math.min(max, left - max);
                plan.add(new int[] { j, put });
                left -= put;
            }
            if (plan.isEmpty()) { over++; continue; }
            int sum = left;
            for (int[] p : plan) sum += p[1];
            if (sum != total) { over++; continue; }
            for (int[] p : plan) { ItemStack c = s.func_77946_l(); c.field_77994_a = p[1]; inv.func_70299_a(p[0], c); }
            ItemStack rest = s.func_77946_l();
            rest.field_77994_a = left;
            inv.func_70299_a(i, rest);
            split++;
            if (left > max) over++;
        }
        return new int[] { split, over };
    }

    static int[] fixPlayer(EntityPlayer p) {
        int[] r = fix(p.field_71071_by, 36);
        if (r[0] > 0) { p.field_71071_by.func_70296_d(); if (p.field_71070_bA != null) p.field_71070_bA.func_75142_b(); }
        return r;
    }

    static int[] fixWorld(World w) {
        int split = 0, over = 0;
        if (w == null || w.field_147482_g == null) return new int[] { 0, 0 };
        for (Object o : new ArrayList<Object>(w.field_147482_g)) {
            try {
                if (!(o instanceof IInventory)) continue;
                IInventory ii = (IInventory) o;
                if (ii.func_70302_i_() < 9) continue; // storage only; machines are left alone
                int[] r = fix(ii, ii.func_70302_i_());
                if (r[0] > 0) ((TileEntity) o).func_70296_d();
                split += r[0]; over += r[1];
            } catch (Throwable ignored) {}
        }
        return new int[] { split, over };
    }

    static List<EntityPlayerMP> players() {
        List<EntityPlayerMP> l = new ArrayList<EntityPlayerMP>();
        try { for (Object o : MinecraftServer.func_71276_C().func_71203_ab().field_72404_b) if (o instanceof EntityPlayerMP) l.add((EntityPlayerMP) o); } catch (Throwable ignored) {}
        return l;
    }

    static class Cmd extends CommandBase {
        @Override public String func_71517_b() { return "megastacks"; }
        @Override public String func_71518_a(ICommandSender s) { return "/megastacks [1スタックの数]"; }
        @Override public int func_82362_a() { return 2; }
        public int compareTo(Object o) { return func_71517_b().compareTo(((net.minecraft.command.ICommand) o).func_71517_b()); }

        private static void say(ICommandSender s, String t) { s.func_145747_a(new ChatComponentText(t)); }

        @Override
        public void func_71515_b(ICommandSender s, String[] a) {
            if (a.length == 0) {
                say(s, "§6[Mega Stacks] §f1スタック = " + Hook.N + " 個 §7（16個の物は " + Hook.limit(16) + " 個、1個の物は 1 個のまま）");
                return;
            }
            int v;
            try { v = Integer.parseInt(a[0]); } catch (NumberFormatException ex) { throw new WrongUsageException("数値を指定してください: " + func_71518_a(s)); }
            if (v < MIN || v > MAX) throw new WrongUsageException(MIN + "〜" + MAX + " の範囲で指定してください");
            int old = Hook.N;
            Hook.N = v;
            save();
            for (EntityPlayerMP p : players()) net.sendTo(new Sync(v), p);
            say(s, "§6[Mega Stacks] §f1スタックを " + old + " → " + v + " 個に変更しました");
            if (v < old) {
                int split = 0, over = 0;
                for (EntityPlayerMP p : players()) { int[] r = fixPlayer(p); split += r[0]; over += r[1]; }
                for (Integer id : DimensionManager.getIDs()) { int[] r = fixWorld(DimensionManager.getWorld(id)); split += r[0]; over += r[1]; }
                say(s, "§7上限を超えたスタック: 空きへ分けた " + split + " 件、空きがなく残っている " + over + " 件");
                if (over > 0) say(s, "§7残った分は減ることはありません。取り出すと上限ごとに分かれます。");
            }
        }
    }
}
