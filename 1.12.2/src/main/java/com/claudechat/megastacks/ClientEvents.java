package com.claudechat.megastacks;

import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Client only (registered from MegaStacks.preInit on the client side). */
public class ClientEvents {
    /** Tooltip: exact count for big stacks. */
    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent e) {
        ItemStack s = e.getItemStack();
        if (!s.func_190926_b() && s.func_190916_E() >= 1000) e.getToolTip().add("§7個数: §f" + String.format("%,d", s.func_190916_E()));
    }
}
