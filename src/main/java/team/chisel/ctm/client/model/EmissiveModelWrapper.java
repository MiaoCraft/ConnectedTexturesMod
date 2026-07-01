package team.chisel.ctm.client.model;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;
import javax.annotation.Nonnull;

import com.google.gson.JsonElement;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.ChunkRenderTypeSet;

import org.jetbrains.annotations.NotNull;

import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.core.BlockPos;

import net.minecraft.resources.ResourceLocation;

import team.chisel.ctm.client.texture.IMetadataSectionCTM;
import team.chisel.ctm.client.util.ResourceUtil;

/**
 * Wraps a BakedModel to apply emissive (fullbright) lighting to quads
 * whose sprite has CTM metadata with an {@code extra.light} value.
 * Non-emissive quads pass through unchanged.
 */
public class EmissiveModelWrapper implements IDynamicBakedModel {

    private final BakedModel parent;
    private final int defaultEmissiveLight;
    // Sprite names that have emissive metadata; if empty, all quads get defaultLight
    private final Set<ResourceLocation> emissiveSprites;

    private EmissiveModelWrapper(BakedModel parent, int emissiveLight,
                                  Set<ResourceLocation> emissiveSprites) {
        this.parent = parent;
        this.defaultEmissiveLight = emissiveLight;
        this.emissiveSprites = emissiveSprites;
    }

    // ---- factory ---------------------------------------------------------------

    public static BakedModel wrapIfEmissive(BakedModel model) {
        EmissiveScanResult scan = scanModel(model);
        return scan.hasEmissive()
                ? new EmissiveModelWrapper(model, scan.defaultLight, scan.emissiveSprites)
                : model;
    }

    // ---- scan ----------------------------------------------------------------

    private static class EmissiveScanResult {
        int defaultLight = -1;
        final Set<ResourceLocation> emissiveSprites = new HashSet<>();

        boolean hasEmissive() {
            return defaultLight >= 0 || !emissiveSprites.isEmpty();
        }
    }

    private static EmissiveScanResult scanModel(BakedModel model) {
        EmissiveScanResult result = new EmissiveScanResult();

        int p = readLight(model.getParticleIcon());
        if (p >= 0) {
            result.emissiveSprites.add(model.getParticleIcon().getName());
            result.defaultLight = p;
        }

        RandomSource rand = RandomSource.create();
        Direction[] dirs = { null, Direction.DOWN, Direction.UP, Direction.NORTH,
                Direction.SOUTH, Direction.WEST, Direction.EAST };
        for (Direction dir : dirs) {
            for (BakedQuad quad : model.getQuads(null, dir, rand)) {
                int l = readLight(quad.getSprite());
                if (l >= 0) {
                    result.emissiveSprites.add(quad.getSprite().getName());
                    if (result.defaultLight < 0) result.defaultLight = l;
                }
            }
        }
        return result;
    }

    /** Read packed light from sprite CTM metadata; -1 if absent. */
    private static int readLight(@Nullable TextureAtlasSprite sprite) {
        if (sprite == null) return -1;
        try {
            Optional<IMetadataSectionCTM> meta = ResourceUtil.getMetadata(sprite);
            if (meta.isPresent()) {
                JsonElement le = meta.get().getExtraData().get("light");
                if (le != null && le.isJsonPrimitive()
                        && le.getAsJsonPrimitive().isNumber()) {
                    int val = Mth.clamp(le.getAsInt(), 0, 15);
                    return LightTexture.pack(val, val);
                }
            }
        } catch (IOException ignored) {}
        return -1;
    }

    // ---- IDynamicBakedModel ----------------------------------------------------

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state,
                                              @Nullable Direction side,
                                              @NotNull RandomSource rand,
                                              @NotNull ModelData data,
                                              @Nullable RenderType renderType) {
        return transformQuads(parent.getQuads(state, side, rand, data, renderType));
    }

    @Override
    public boolean usesBlockLight()                   { return parent.usesBlockLight(); }
    @Override
    public @NotNull ModelData getModelData(@Nonnull BlockAndTintGetter level,
                                           @Nonnull BlockPos pos,
                                           @Nonnull BlockState state,
                                           @Nonnull ModelData modelData) {
        return parent.getModelData(level, pos, state, modelData);
    }
    @Override
    public TextureAtlasSprite getParticleIcon()       { return parent.getParticleIcon(); }
    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        return parent.getParticleIcon(data);
    }
    @Override
    public ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state,
                                              @NotNull RandomSource rand,
                                              @NotNull ModelData data) {
        return parent.getRenderTypes(state, rand, data);
    }
    @Override
    public List<RenderType> getRenderTypes(ItemStack itemStack, boolean fabulous) {
        return parent.getRenderTypes(itemStack, fabulous);
    }
    @Override
    public ItemOverrides getOverrides()               { return parent.getOverrides(); }
    @Override
    public boolean useAmbientOcclusion()              { return parent.useAmbientOcclusion(); }
    @Override
    public boolean isGui3d()                          { return parent.isGui3d(); }
    @Override
    public boolean isCustomRenderer()                 { return parent.isCustomRenderer(); }
    @Override
    public @NotNull ItemTransforms getTransforms()    { return parent.getTransforms(); }

    @Override
    public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
        List<BakedModel> passes = parent.getRenderPasses(itemStack, fabulous);
        // Shortcut: most models return [this]; wrap self once
        if (passes.size() == 1 && passes.get(0) == parent) {
            return List.of(this);
        }
        List<BakedModel> wrapped = new ArrayList<>(passes.size());
        for (BakedModel pass : passes) {
            wrapped.add(new EmissiveModelWrapper(pass, defaultEmissiveLight,
                    emissiveSprites));
        }
        return wrapped;
    }

    // ---- quad transform --------------------------------------------------------

    private List<BakedQuad> transformQuads(List<BakedQuad> quads) {
        if (defaultEmissiveLight < 0) return quads;
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            out.add(transformQuad(quad));
        }
        return out;
    }

    private BakedQuad transformQuad(BakedQuad quad) {
        ResourceLocation name = quad.getSprite().getName();
        // Per-sprite gating: only transform quads whose sprite is emissive
        if (!emissiveSprites.isEmpty() && !emissiveSprites.contains(name)) {
            return quad;
        }
        int light = emissiveSprites.isEmpty() ? defaultEmissiveLight : readLight(quad.getSprite());
        if (light < 0) light = defaultEmissiveLight;

        int[] src = quad.getVertices();
        int[] dst = src.clone();
        for (int v = 0; v < 4; v++) {
            dst[v * 8 + 6] = light; // UV2 (lightmap); base+7 = normal — untouched
        }
        return new BakedQuad(dst, quad.getTintIndex(), quad.getDirection(),
                quad.getSprite(), quad.isShade());
    }
}