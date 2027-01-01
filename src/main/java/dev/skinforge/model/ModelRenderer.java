package dev.skinforge.model;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;

/**
 * Draws a {@link CustomPlayerModel} in the pose of a vanilla player model.
 *
 * <p>Since 1.21.9 entities are drawn later from a command queue, while the vanilla model instance is
 * shared between players. All joint angles are therefore copied into the matrix stack right away.
 */
public final class ModelRenderer {
    private static final float PIXEL = 1.0F / 16.0F;

    private ModelRenderer() {
    }

    public static void submit(LoadedAsset.Model asset, PlayerEntityModel pose, @Nullable ModelPhysics physics, Identifier playerSkin,
                              MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
        for (Bone bone : asset.model().roots()) {
            submitRoot(asset, bone, part(pose, bone.anchor), physics, playerSkin, matrices, queue, light, overlay, color);
        }
    }

    /** Draws only the bones that follow one arm, for the first-person hand. */
    public static boolean submitArm(LoadedAsset.Model asset, ModelPart arm, Anchor anchor, @Nullable ModelPhysics physics,
                                    Identifier playerSkin, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
        boolean drawn = false;
        for (Bone bone : asset.model().roots()) {
            if (bone.anchor == anchor) {
                submitRoot(asset, bone, arm, physics, playerSkin, matrices, queue, light, OverlayTexture.DEFAULT_UV, -1);
                drawn = true;
            }
        }
        return drawn;
    }

    private static ModelPart part(PlayerEntityModel model, @Nullable Anchor anchor) {
        return switch (anchor) {
            case HEAD -> model.head;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
            case BODY -> model.body;
            // Free bones such as a tail at the top level move with the torso.
            case null -> model.body;
        };
    }

    private static void submitRoot(LoadedAsset.Model asset, Bone bone, ModelPart part, @Nullable ModelPhysics physics, Identifier playerSkin,
                                   MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
        if (!part.visible) {
            return;
        }
        matrices.push();
        // How far vanilla moved the joint, e.g. while sneaking.
        var rest = part.getDefaultTransform();
        translate(matrices, part.originX - rest.x(), part.originY - rest.y(), part.originZ - rest.z());
        if (bone.parentRest != null) {
            Matrix4f parent = new Matrix4f(bone.parentRest);
            parent.setTranslation(parent.m30() * PIXEL, parent.m31() * PIXEL, parent.m32() * PIXEL);
            matrices.multiplyPositionMatrix(parent);
        }

        float x = bone.anchor == null ? Anchor.BODY.pivotX : bone.pivotX;
        float y = bone.anchor == null ? Anchor.BODY.pivotY : bone.pivotY;
        float z = bone.anchor == null ? Anchor.BODY.pivotZ : bone.pivotZ;
        translate(matrices, x, y, z);
        matrices.multiply(new Quaternionf().rotationZYX(part.roll, part.yaw, part.pitch));
        if (part.xScale != 1.0F || part.yScale != 1.0F || part.zScale != 1.0F) {
            matrices.scale(part.xScale, part.yScale, part.zScale);
        }
        translate(matrices, -x, -y, -z);
        submitBone(asset, bone, physics, playerSkin, matrices, queue, light, overlay, color);
        matrices.pop();
    }

    private static void submitBone(LoadedAsset.Model asset, Bone bone, @Nullable ModelPhysics physics, Identifier playerSkin,
                                   MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, int color) {
        matrices.push();
        translate(matrices, bone.pivotX, bone.pivotY, bone.pivotZ);
        if (physics != null && bone.physics != null) {
            matrices.multiply(new Quaternionf().rotationZYX(physics.roll(bone), physics.yaw(bone), physics.pitch(bone)));
        }
        if (bone.pitch != 0.0F || bone.yaw != 0.0F || bone.roll != 0.0F) {
            matrices.multiply(new Quaternionf().rotationZYX(bone.roll, bone.yaw, bone.pitch));
        }
        translate(matrices, -bone.pivotX, -bone.pivotY, -bone.pivotZ);

        for (Map.Entry<Integer, List<Quad>> entry : bone.quads().entrySet()) {
            List<Quad> quads = entry.getValue();
            Identifier texture = asset.texture(entry.getKey(), playerSkin);
            queue.submitCustom(matrices, RenderLayers.entityTranslucent(texture),
                (matrix, vertices) -> draw(quads, matrix, vertices, light, overlay, color));
        }
        for (Bone child : bone.children) {
            submitBone(asset, child, physics, playerSkin, matrices, queue, light, overlay, color);
        }
        matrices.pop();
    }

    private static void draw(List<Quad> quads, MatrixStack.Entry matrix, VertexConsumer vertices, int light, int overlay, int color) {
        for (Quad quad : quads) {
            float[] positions = quad.positions();
            float[] uvs = quad.uvs();
            for (int i = 0; i < 4; i++) {
                vertices.vertex(matrix, positions[i * 3] * PIXEL, positions[i * 3 + 1] * PIXEL, positions[i * 3 + 2] * PIXEL)
                    .color(color)
                    .texture(uvs[i * 2], uvs[i * 2 + 1])
                    .overlay(overlay)
                    .light(light)
                    .normal(matrix, quad.normalX(), quad.normalY(), quad.normalZ());
            }
        }
    }

    private static void translate(MatrixStack matrices, float x, float y, float z) {
        matrices.translate(x * PIXEL, y * PIXEL, z * PIXEL);
    }
}
