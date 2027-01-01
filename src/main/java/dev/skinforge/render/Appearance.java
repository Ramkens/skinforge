package dev.skinforge.render;

import dev.skinforge.config.Assignment;
import dev.skinforge.config.OverrideResolver;
import dev.skinforge.model.LoadedAsset;
import org.jspecify.annotations.Nullable;

/** What a player should look like right now. */
public record Appearance(OverrideResolver.Source source, Assignment display, LoadedAsset asset) {
    public LoadedAsset.@Nullable Skin skin() {
        return asset instanceof LoadedAsset.Skin skin ? skin : null;
    }

    public LoadedAsset.@Nullable Model model() {
        return asset instanceof LoadedAsset.Model model ? model : null;
    }
}
