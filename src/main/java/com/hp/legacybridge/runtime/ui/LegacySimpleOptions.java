package com.hp.legacybridge.runtime.ui;

import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.WarningScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

public class LegacySimpleOptions extends OptionsSubScreen {
    private final OptionInstance<?>[] smallOptions;

    public LegacySimpleOptions(Screen previous, Options options, Component title, OptionInstance<?>[] entries) {
        super(previous, options, title);
        this.smallOptions = entries;
    }

    @Override protected void addOptions() { list.addSmall(smallOptions); }
    @Override protected void addFooter() { createFooter(); }
    protected void createFooter() { super.addFooter(); }
    public void updateNarratorButton() {
        if (narratorButton != null) narratorButton.setValue(options.narrator().get());
    }

    // 新版不再显示该警告。只为旧界面索引保留独立的类标识，不能把其他警告当作它。
    public abstract static class RetiredRealmsWarning extends WarningScreen {
        private RetiredRealmsWarning(Component title, Component text, Component narration) { super(title, text, narration); }
    }
}
