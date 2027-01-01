package dev.skinforge.model;

import net.minecraft.util.Identifier;

import java.util.List;

/** An asset whose textures are on the GPU and that is ready to be drawn. */
public sealed interface LoadedAsset {
    List<Identifier> ownedTextures();

    record Skin(Identifier texture, boolean slim) implements LoadedAsset {
        @Override
        public List<Identifier> ownedTextures() {
            return List.of(texture);
        }
    }

    /** {@code textures} follows the model's texture indices; a null entry means "use the player's skin". */
    record Model(CustomPlayerModel model, List<Identifier> textures) implements LoadedAsset {
        @Override
        public List<Identifier> ownedTextures() {
            return textures.stream().filter(java.util.Objects::nonNull).toList();
        }

        public Identifier texture(int index, Identifier fallback) {
            Identifier texture = index < textures.size() ? textures.get(index) : null;
            return texture == null ? fallback : texture;
        }
    }
}
