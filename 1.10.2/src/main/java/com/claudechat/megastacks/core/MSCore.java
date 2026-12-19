package com.claudechat.megastacks.core;

import java.util.Map;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

@IFMLLoadingPlugin.Name("MegaStacksCore")
@IFMLLoadingPlugin.MCVersion("1.10.2")
@IFMLLoadingPlugin.SortingIndex(1001)
@IFMLLoadingPlugin.TransformerExclusions({ "com.claudechat.megastacks.core" })
public class MSCore implements IFMLLoadingPlugin {
    @Override public String[] getASMTransformerClass() { return new String[] { "com.claudechat.megastacks.core.MSTransformer" }; }
    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public void injectData(Map<String, Object> data) {}
    @Override public String getAccessTransformerClass() { return null; }
}
