package team.chisel.ctm.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import team.chisel.ctm.client.model.EmissiveModelWrapper;

/**
 * Injects into ItemRenderer to wrap returned models with
 * {@link EmissiveModelWrapper} when emissive CTM metadata is detected.
 *
 * Two injection points:
 * <ul>
 *   <li>{@code getModel} RETURN — covers hand/ground/dropped-item rendering.</li>
 *   <li>{@code render} HEAD  — covers GUI/inventory rendering where
 *       CIT-replaced models bypass {@code getModel()}.</li>
 * </ul>
 */
@Mixin(net.minecraft.client.renderer.entity.ItemRenderer.class)
public abstract class ItemRendererMixin {

    @Inject(method = "getModel",
            at = @At("RETURN"),
            cancellable = true,
            require = 1)
    private void ctm$wrapGetModel(ItemStack stack, Level level, LivingEntity entity,
                                   int seed, CallbackInfoReturnable<BakedModel> cir) {
        BakedModel original = cir.getReturnValue();
        if (original != null) {
            BakedModel wrapped = EmissiveModelWrapper.wrapIfEmissive(original);
            if (wrapped != original) {
                cir.setReturnValue(wrapped);
            }
        }
    }

    @ModifyVariable(
            method = "render",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0,
            require = 0)
    private BakedModel ctm$wrapRenderModel(BakedModel model) {
        return model != null ? EmissiveModelWrapper.wrapIfEmissive(model) : null;
    }
}