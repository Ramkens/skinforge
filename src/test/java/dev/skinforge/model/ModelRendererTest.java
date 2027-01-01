package dev.skinforge.model;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Draws the same player twice, once with the vanilla model and once through our parser and renderer,
 * and compares every vertex. No window or GPU is involved.
 */
class ModelRendererTest {
    private static PlayerEntityModel vanilla() {
        PlayerEntityModel model = new PlayerEntityModel(
            TexturedModelData.of(PlayerEntityModel.getTexturedModelData(Dilation.NONE, false), 64, 64).createModel(), false);
        // The test model has no second layer.
        for (ModelPart part : List.of(model.hat, model.jacket, model.leftSleeve, model.rightSleeve, model.leftPants, model.rightPants)) {
            part.visible = false;
        }
        return model;
    }

    private static List<String> drawVanilla(PlayerEntityModel model) {
        Recorder recorder = new Recorder();
        model.getRootPart().render(new MatrixStack(), recorder, 0, 0, -1);
        return recorder.finish();
    }

    private static List<String> drawCustom(PlayerEntityModel pose) throws Exception {
        LoadedAsset.Model asset = new LoadedAsset.Model(BbModelParser.parse(TestModels.steve()), List.of());
        Recorder recorder = new Recorder();
        OrderedRenderCommandQueue queue = (OrderedRenderCommandQueue) Proxy.newProxyInstance(
            ModelRendererTest.class.getClassLoader(), new Class<?>[]{OrderedRenderCommandQueue.class}, (proxy, method, args) -> {
                if (args != null && args.length == 3 && args[2] instanceof OrderedRenderCommandQueue.Custom custom) {
                    custom.render(((MatrixStack) args[0]).peek().copy(), recorder);
                    return null;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        ModelRenderer.submit(asset, pose, null, Identifier.of("skinforge", "test"), new MatrixStack(), queue, 0, 0, -1);
        return recorder.finish();
    }

    @Test
    void matchesVanillaWhileStanding() throws Exception {
        PlayerEntityModel model = vanilla();
        List<String> expected = drawVanilla(model);
        assertEquals(36 * 4, expected.size());
        assertEquals(expected, drawCustom(model));
    }

    @Test
    void matchesVanillaInAnyPose() throws Exception {
        PlayerEntityModel model = vanilla();
        model.head.setAngles(0.4F, -0.7F, 0.1F);
        model.body.pitch = 0.5F;
        model.rightArm.setAngles(-1.3F, 0.2F, 0.3F);
        model.leftArm.setAngles(0.9F, -0.1F, -0.2F);
        model.rightLeg.setAngles(0.6F, 0.05F, 0.0F);
        model.leftLeg.setAngles(-0.6F, 0.0F, 0.1F);
        // Joint shifts as used by vanilla for sneaking.
        model.head.originY += 4.2F;
        model.body.originY += 3.2F;
        model.rightArm.originY += 3.2F;
        model.leftArm.originY += 3.2F;
        model.rightLeg.originZ += 4.0F;
        model.leftLeg.originZ += 4.0F;
        assertEquals(drawVanilla(model), drawCustom(model));
    }

    @Test
    void hiddenPartsStayHidden() throws Exception {
        PlayerEntityModel model = vanilla();
        // A spectator only shows the head.
        for (ModelPart part : List.of(model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg)) {
            part.visible = false;
        }
        assertEquals(24, drawCustom(model).size());
        assertEquals(drawVanilla(model), drawCustom(model));
    }

    /** Collects "position | uv | normal" per vertex, rounded, in a stable order. */
    private static final class Recorder implements VertexConsumer {
        private final List<String> vertices = new ArrayList<>();
        private StringBuilder current;

        private static String round(float... values) {
            StringBuilder text = new StringBuilder();
            for (float value : values) {
                text.append(Math.round(value * 1000.0F)).append(' ');
            }
            return text.append("| ").toString();
        }

        @Override
        public VertexConsumer vertex(float x, float y, float z) {
            current = new StringBuilder(round(x, y, z));
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            current.append(round(u, v));
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            vertices.add(current.append(round(x, y, z)).toString());
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer color(int argb) {
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer lineWidth(float width) {
            return this;
        }

        List<String> finish() {
            return vertices.stream().sorted().toList();
        }
    }
}
