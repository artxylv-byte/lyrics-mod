package com.artlyrics.compat;

import com.artlyrics.render.WorldText;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Minecraft 26.2: skywriting drawn into the sky. The words are drawn into a layer of their own (straight away, not
 * through Minecraft's queue); then {@code shaders/core/sky_lyrics} lays that layer into the sky with light, soft
 * edges and haze, before the land and clouds, so those pass in front of the words.
 */
public final class SkyTextGpu {
	public static final RenderPipeline COMPOSITE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("artlyrics", "pipeline/sky_lyrics"))
			.withVertexShader(Identifier.fromNamespaceAndPath("artlyrics", "core/sky_lyrics"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("artlyrics", "core/sky_lyrics"))
			.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
			.withBindGroupLayout(BindGroupLayout.builder().withUniform("ArtlyricsLyrics", UniformType.UNIFORM_BUFFER).build())
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withDepthStencilState(Optional.empty())
			.withVertexBinding(0, DefaultVertexFormat.POSITION)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withCull(false)
			.build();

	private static TextureTarget layer;
	private static GpuBuffer quad;
	private static GpuBuffer params;
	private static Boolean valid;
	private static GpuBuffer noFog;
	private static GpuBufferSlice savedFog;
	private static StagedVertexBuffer staged;
	private static final Map<RenderType, StagedVertexBuffer.Draw> draws = new LinkedHashMap<>();

	private SkyTextGpu() {
	}

	public static void register() {
		RenderPipelines.register(COMPOSITE);
	}

	/** Whether the shaders compiled on this computer. */
	public static boolean available() {
		if (valid == null) {
			valid = SkyGpu.worldAvailable() && RenderSystem.getDevice().precompilePipeline(COMPOSITE).isValid();
		}
		return valid;
	}

	/** Starts drawing into the lyrics layer: text given to the returned sink until {@link #end} goes there. */
	public static WorldText begin() {
		RenderTarget main = SkyGpu.mainTarget();
		if (layer == null) {
			layer = new TextureTarget("Artlyrics sky lyrics", main.width, main.height, true, GpuFormat.RGBA8_UNORM);
		} else if (layer.width != main.width || layer.height != main.height) {
			layer.resize(main.width, main.height);
		}
		// Depth is reversed in 26.x: 0 is the far end.
		RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(layer.getColorTexture(), new Vector4f(0f, 0f, 0f, 0f), layer.getDepthTexture(), 0.0);
		RenderSystem.outputColorTextureOverride = layer.getColorTextureView();
		RenderSystem.outputDepthTextureOverride = layer.getDepthTextureView();
		if (noFog == null) {
			noFog = RenderSystem.getDevice().createBuffer(() -> "Artlyrics no fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 48);
			try (MemoryStack stack = MemoryStack.stackPush()) {
				ByteBuffer data = Std140Builder.onStack(stack, 48)
						.putVec4(0f, 0f, 0f, 0f)
						.putFloat(1e7f).putFloat(2e7f).putFloat(1e7f).putFloat(2e7f).putFloat(2e7f).putFloat(2e7f)
						.get();
				RenderSystem.getDevice().createCommandEncoder().writeToBuffer(noFog.slice(), data);
			}
		}
		savedFog = RenderSystem.getShaderFog();
		RenderSystem.setShaderFog(noFog.slice());
		if (staged == null) {
			staged = new StagedVertexBuffer(() -> "Artlyrics sky lyrics", 1 << 18);
		}
		draws.clear();
		Font font = Minecraft.getInstance().font;
		return (text, x, y, argb, shadow, pose, seeThrough, outline) -> {
			Font.DisplayMode mode = seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.POLYGON_OFFSET;
			FormattedCharSequence seq = text.getVisualOrderText();
			if (outline != 0) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						if (dx != 0 || dy != 0) {
							add(font.prepareText(seq, x + dx, y + dy, outline, false, false, 0), pose, mode);
						}
					}
				}
			}
			add(font.prepareText(seq, x, y, argb, shadow && outline == 0, false, 0), pose, mode);
		};
	}

	private static void add(Font.PreparedText prepared, Matrix4f pose, Font.DisplayMode mode) {
		prepared.visit(new Font.GlyphVisitor() {
			@Override
			public void acceptRenderable(TextRenderable glyph) {
				RenderType type = glyph.renderType(mode);
				StagedVertexBuffer.Draw draw = draws.computeIfAbsent(type, t -> staged.appendDraw(t.format(), t.primitiveTopology()));
				glyph.render(pose, staged.getVertexBuilder(draw), Mc.FULL_BRIGHT, false);
			}
		});
	}

	/** Draws what was given to the sink into the layer. */
	public static void end() {
		try {
			if (!draws.isEmpty()) {
				staged.upload();
				for (Map.Entry<RenderType, StagedVertexBuffer.Draw> e : draws.entrySet()) {
					StagedVertexBuffer.ExecuteInfo info = staged.getExecuteInfo(e.getValue());
					if (info != null) {
						e.getKey().prepare().drawFromBuffer(info);
					}
				}
			}
			staged.endFrame();
			draws.clear();
		} finally {
			RenderSystem.outputColorTextureOverride = null;
			RenderSystem.outputDepthTextureOverride = null;
			if (savedFog != null) {
				RenderSystem.setShaderFog(savedFog);
			}
		}
	}

	/** Lays the lyrics layer into the sky (see the 1.21.11 version for the parameters). */
	public static void composite(float seconds, int look, float glow, float daylight, float radiansPerFontPx, float shadow, int[] area) {
		if (layer == null || area != null && (area[2] <= 0 || area[3] <= 0)) {
			return; // nothing on screen
		}
		if (params == null) {
			params = RenderSystem.getDevice().createBuffer(() -> "Artlyrics sky lyrics", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 32);
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer data = Std140Builder.onStack(stack, 32)
					.putVec4(seconds, look, glow, daylight)
					.putVec4(radiansPerFontPx, shadow, 0f, 0f)
					.get();
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(params.slice(), data);
		}
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
		RenderTarget main = SkyGpu.mainTarget();
		// Written before the pass opens: buffers can't be written while one is open.
		GpuBuffer areaVertices = area == null ? null : areaQuad(area);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Artlyrics sky lyrics", main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(COMPOSITE);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setUniform("ArtlyricsLyrics", params);
			pass.bindTexture("Sampler0", layer.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			if (area == null) {
				pass.setVertexBuffer(0, SkyGpu.screenTriangle().slice());
				pass.draw(3, 1, 0, 0);
			} else {
				// Only where the words are (see ScreenBounds): a rectangle instead of the whole screen. (Not a scissor:
				// that's state other mods' renderers, like Sodium's terrain, would keep drawing with.)
				pass.setVertexBuffer(0, areaVertices.slice());
				pass.draw(6, 1, 0, 0);
			}
		}
	}

	/** Size of the picture the world is drawn into, in pixels: {width, height}. */
	public static int[] screenSize() {
		RenderTarget main = SkyGpu.mainTarget();
		return new int[] {main.width, main.height};
	}

	/** The camera's rotation for the sky stage (what the composite works out directions with). */
	public static Matrix4f viewMatrix() {
		return RenderSystem.getModelViewMatrixCopy();
	}

	/** Two triangles covering just {@code area} ({x, y, width, height} in pixels from the bottom-left), in clip space. */
	private static GpuBuffer areaQuad(int[] area) {
		if (quad == null) {
			quad = RenderSystem.getDevice().createBuffer(() -> "Artlyrics sky lyrics area", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, 6 * 12);
		}
		int[] size = screenSize();
		float x0 = area[0] * 2f / size[0] - 1f;
		float x1 = (area[0] + area[2]) * 2f / size[0] - 1f;
		float y0 = area[1] * 2f / size[1] - 1f;
		float y1 = (area[1] + area[3]) * 2f / size[1] - 1f;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer data = stack.malloc(6 * 12).order(java.nio.ByteOrder.nativeOrder());
			float[] corners = {x0, y0, x1, y0, x1, y1, x0, y0, x1, y1, x0, y1};
			for (int i = 0; i < corners.length; i += 2) {
				data.putFloat(corners[i]).putFloat(corners[i + 1]).putFloat(0f);
			}
			data.flip();
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(quad.slice(), data);
		}
		return quad;
	}
}
