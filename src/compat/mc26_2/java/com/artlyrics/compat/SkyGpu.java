package com.artlyrics.compat;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Minecraft 26.2: the GPU side of the animated skies. The world sky is one screen-covering triangle drawn with
 * {@code shaders/core/sky_world}, which works out every pixel from the direction it looks in; menu previews use
 * {@code sky_gui}, drawn like a picture.
 */
public final class SkyGpu {
	private static final String MOD_ID = "artlyrics";
	private static final Identifier WHITE = id("textures/sky/white.png");

	public static final RenderPipeline WORLD = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
			.withLocation(id("pipeline/sky_world"))
			.withVertexShader(id("core/sky_world"))
			.withFragmentShader(id("core/sky_world"))
			.withBindGroupLayout(BindGroupLayout.builder().withUniform("ArtlyricsSky", UniformType.UNIFORM_BUFFER).build())
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(Optional.empty())
			.withVertexBinding(0, DefaultVertexFormat.POSITION)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withCull(false)
			.build();

	public static final RenderPipeline GUI = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
			.withLocation(id("pipeline/sky_gui"))
			.withVertexShader(id("core/sky_gui"))
			.withFragmentShader(id("core/sky_gui"))
			.build();

	private static GpuBuffer triangle;
	private static GpuBuffer params;
	private static Boolean worldValid;
	private static Boolean guiValid;

	private SkyGpu() {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** Registers the pipelines so they're compiled with the game's other shaders. */
	public static void register() {
		RenderPipelines.register(WORLD);
		RenderPipelines.register(GUI);
	}

	public static void reset() {
		worldValid = null;
		guiValid = null;
	}

	/** Whether the sky shader compiled on this computer. */
	public static boolean worldAvailable() {
		if (worldValid == null) {
			worldValid = RenderSystem.getDevice().precompilePipeline(WORLD).isValid();
		}
		return worldValid;
	}

	public static boolean guiAvailable() {
		if (guiValid == null) {
			guiValid = RenderSystem.getDevice().precompilePipeline(GUI).isValid();
		}
		return guiValid;
	}

	static RenderTarget mainTarget() {
		return Minecraft.getInstance().gameRenderer.mainRenderTarget();
	}

	/** Draws the sky over Minecraft's into the main picture. Call before the terrain is drawn. */
	public static void drawWorld(float seconds, int sky, float strength, boolean stars, float daylight, int detail) {
		if (!worldAvailable()) {
			return;
		}
		ensureBuffers();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer data = Std140Builder.onStack(stack, 32)
					.putVec4(seconds, sky, strength, stars ? 1f : 0f)
					.putVec4(daylight, detail, 0f, 0f)
					.get();
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(params.slice(), data);
		}
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
		RenderTarget target = mainTarget();
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
				.createRenderPass(() -> "Artlyrics sky", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(WORLD);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setUniform("ArtlyricsSky", params);
			pass.setVertexBuffer(0, triangle.slice());
			pass.draw(3, 1, 0, 0);
		}
	}

	private static void ensureBuffers() {
		if (triangle != null) {
			return;
		}
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(3 * DefaultVertexFormat.POSITION.getVertexSize())) {
			BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION);
			builder.addVertex(-1f, -1f, 0f);
			builder.addVertex(3f, -1f, 0f);
			builder.addVertex(-1f, 3f, 0f);
			try (MeshData mesh = builder.buildOrThrow()) {
				triangle = RenderSystem.getDevice().createBuffer(() -> "Artlyrics sky triangle", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
			}
		}
		params = RenderSystem.getDevice().createBuffer(() -> "Artlyrics sky", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 32);
	}

	/** One triangle covering the screen (positions in clip space). */
	static GpuBuffer screenTriangle() {
		ensureBuffers();
		return triangle;
	}

	/** A live preview of a sky in the rectangle (x, y, w, h). Time goes in the vertex color. */
	public static void drawPreview(GuiGraphicsExtractor graphics, int sky, double seconds, int x, int y, int w, int h, float alpha) {
		int ticks = (int) Math.floorMod(Math.round(seconds * 20.0), 65536L);
		int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
		int color = (a << 24) | ((sky & 0xFF) << 16) | ticks;
		graphics.blit(GUI, WHITE, x, y, 0f, 0f, w, h, w, h, color);
	}
}
