package com.buuz135.darkmodeeverywhere;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.netty.util.concurrent.DefaultEventExecutor;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.FutureListener;
import io.netty.util.concurrent.Promise;
import it.unimi.dsi.fastutil.objects.Object2BooleanMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class ClientProxy {
    private final EventExecutor eventExecutor;
    public static Object2BooleanMap<String> BLACKLISTED_ELEMENTS = new Object2BooleanOpenHashMap<>();
    public static List<String> MODDED_BLACKLIST = new ArrayList<>();
    public static ShaderConfig CONFIG = new ShaderConfig();
    public static Map<ShaderConfig.ShaderValue, ShaderInstance> TEX_SHADERS = new HashMap<>();
    public static Map<ShaderConfig.ShaderValue, ShaderInstance> TEX_COLOR_SHADERS = new HashMap<>();
    private static HashMap<ResourceLocation, Promise<ShaderInstance>> ON_SHADERS_LOADED = new HashMap<>();
    public static List<ShaderConfig.ShaderValue> SHADER_VALUES = new ArrayList<>();
    public static ShaderConfig.ShaderValue SELECTED_SHADER_VALUE = null;
    // True while GameRenderer draws the HUD (Gui.render). Only touched on the render thread, see GameRenderMixin.
    public static boolean RENDERING_HUD = false;

    public ClientProxy() {
        eventExecutor = new DefaultEventExecutor();
        DarkModeEverywhere.init();
    }

    private void registerShaderForLoading(ShaderLoader shaderLoader, ResourceLocation shaderResourceLocation, VertexFormat format) {
        try {
            DarkModeEverywhere.LOGGER.debug("Registering shader {} for loading", shaderResourceLocation);
            ON_SHADERS_LOADED.put(shaderResourceLocation, eventExecutor.newPromise());
            shaderLoader.register(shaderResourceLocation, format, shaderInstance -> {
                DarkModeEverywhere.LOGGER.debug("Shader {} has loaded, resolving promise", shaderResourceLocation);
                ON_SHADERS_LOADED.get(shaderResourceLocation).setSuccess(shaderInstance);
            });
        } catch (IOException e) {
            DarkModeEverywhere.LOGGER.trace("Failed to register shader", e);
        }
    }

    public void listenForShaderLoaded(ShaderLoader shaderLoader, ResourceLocation shaderResourceLocation, VertexFormat format, Consumer<ShaderInstance> onLoaded) {
        if (!(ON_SHADERS_LOADED.containsKey(shaderResourceLocation))) {
            registerShaderForLoading(shaderLoader, shaderResourceLocation, format);
        }

        Promise<ShaderInstance> onLoadedPromise = ON_SHADERS_LOADED.get(shaderResourceLocation);
        FutureListener<ShaderInstance> listener = (Future<ShaderInstance> shaderInstance) -> onLoaded.accept(shaderInstance.get());
        onLoadedPromise.addListener(listener);
    }

    public void registerAllShaders(ShaderLoader shaderLoader){
        TEX_SHADERS = new HashMap<>();
        TEX_COLOR_SHADERS = new HashMap<>();
        ON_SHADERS_LOADED = new HashMap<>();
        SHADER_VALUES = new ArrayList<>();
        for (ShaderConfig.ShaderValue shaderValue : CONFIG.getShaders()) {
            SHADER_VALUES.add(shaderValue);
            if (shaderValue == null) continue;
            listenForShaderLoaded(shaderLoader, shaderValue.texShaderLocation, DefaultVertexFormat.POSITION_TEX, shaderInstance -> TEX_SHADERS.put(shaderValue, shaderInstance));
            listenForShaderLoaded(shaderLoader, shaderValue.texColorShaderLocation, DefaultVertexFormat.POSITION_TEX_COLOR, shaderInstance -> TEX_COLOR_SHADERS.put(shaderValue, shaderInstance));
        }
        SELECTED_SHADER_VALUE = SHADER_VALUES.get(CONFIG.getSelectedShaderIndex());
        RenderedClassesTracker.start();
    }

    public static ShaderInstance getSelectedTexShader() {
        return TEX_SHADERS.get(SELECTED_SHADER_VALUE);
    }

    public static ShaderInstance getSelectedTexColorShader() {
        return TEX_COLOR_SHADERS.get(SELECTED_SHADER_VALUE);
    }

    public static ShaderConfig.ShaderValue getSelectedShaderValue() {
        return SELECTED_SHADER_VALUE;
    }

    public void onConfigReload() {
        BLACKLISTED_ELEMENTS.clear();
    }

    private static boolean blacklistContains(List<? extends String> blacklist, String elementName) {
        return blacklist.stream().anyMatch(elementName::contains);
    }

    public static boolean isElementNameBlacklisted(String elementName) {
        return BLACKLISTED_ELEMENTS.computeIfAbsent(elementName, (String name) -> {
            DarkModeEverywhere.LOGGER.debug("Considering {} for element blacklist", name);
            RenderedClassesTracker.add(name);
            return blacklistContains(MODDED_BLACKLIST, name) || blacklistContains(DarkConfig.CLIENT.METHOD_SHADER_BLACKLIST.get(), name);
        });
    }

    public void addShaderBlacklist(String classMethodBlacklist) {
        MODDED_BLACKLIST.add(classMethodBlacklist);
        BLACKLISTED_ELEMENTS.clear();
    }

    private int getNextShaderValueIndex() {
        if (Screen.hasShiftDown()) {
            return 0;
        }

        int nextShaderIndex = SHADER_VALUES.indexOf(SELECTED_SHADER_VALUE) + 1;
        if (nextShaderIndex >= SHADER_VALUES.size()){
            return 0;
        }

        return nextShaderIndex;
    }

    private Tooltip getShaderSwitchButtonTooltip() {
        MutableComponent tooltipComponent = (SELECTED_SHADER_VALUE == null ? Component.translatable("gui." + DarkModeEverywhere.MODID + ".light_mode") : SELECTED_SHADER_VALUE.displayName).plainCopy();
        tooltipComponent.append(Component.literal("\n"));
        tooltipComponent.append(Component.translatable("gui.tooltip." + DarkModeEverywhere.MODID + ".shader_switch_tooltip").withStyle(ChatFormatting.GRAY));

        return Tooltip.create(tooltipComponent);
    }

    public void openGui(Screen screen, Consumer<Button> addButton){
       if ((screen instanceof AbstractContainerScreen && DarkConfig.CLIENT.SHOW_BUTTON_IN_INVENTORY.get()) || (screen instanceof TitleScreen && DarkConfig.CLIENT.SHOW_BUTTON_IN_TITLE_SCREEN.get())){
           int x = DarkConfig.CLIENT.GUI_BUTTON_X_OFFSET.get();
           int y = DarkConfig.CLIENT.GUI_BUTTON_Y_OFFSET.get();
           if (screen instanceof TitleScreen){
               x = DarkConfig.CLIENT.TITLE_SCREEN_BUTTON_X_OFFSET.get();
               y = DarkConfig.CLIENT.TITLE_SCREEN_BUTTON_Y_OFFSET.get();
           }

           Button.Builder buttonBuilder = Button.builder(
               Component.translatable("gui." + DarkModeEverywhere.MODID + ".dark_mode"),
               button -> {
                   int selectedShaderIndex = getNextShaderValueIndex();
                   CONFIG.setSelectedShaderIndex(selectedShaderIndex);
                   SELECTED_SHADER_VALUE = SHADER_VALUES.get(selectedShaderIndex);
                   button.setTooltip(getShaderSwitchButtonTooltip());
               });

           buttonBuilder.pos(x, screen.height - 19 - y);
           buttonBuilder.size(60, 20);

           buttonBuilder.tooltip(getShaderSwitchButtonTooltip());
           addButton.accept(buttonBuilder.build());
       }
    }

    @FunctionalInterface
    public interface ShaderLoader {
        void register(ResourceLocation shaderResourceLocation, VertexFormat format, Consumer<ShaderInstance> onLoaded) throws IOException;
    }
}
