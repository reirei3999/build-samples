package dev.buildsamples.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.buildsamples.client.ui.SampleBrowserScreen;
import dev.buildsamples.client.ui.SamplePreviewRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class BuildSamplesClient implements ClientModInitializer {
    private static final long PLACE_COOLDOWN_MS = 220L;
    private static long lastPlaceAtMs;

    private static final KeyMapping.Category CONTROLS_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("build_samples", "controls"));

    private static KeyMapping keyOpenBrowser;
    private static KeyMapping keyRotate;
    private static KeyMapping keyMirror;
    private static KeyMapping keyGridSnap;
    private static KeyMapping keyPlace;
    private static KeyMapping keyLock;
    private static KeyMapping keyCancel;
    private static KeyMapping keyUndo;
    private static KeyMapping keyRedo;
    private static KeyMapping keyNudgeUp;
    private static KeyMapping keyNudgeDown;
    private static KeyMapping keyNudgeWest;
    private static KeyMapping keyNudgeEast;
    private static KeyMapping keyNudgeNorth;
    private static KeyMapping keyNudgeSouth;
    private static KeyMapping keyLayerMode;
    private static KeyMapping keyLayerUp;
    private static KeyMapping keyLayerDown;
    private static KeyMapping keyRerollVariation;
    private static KeyMapping keyCapturePos;
    private static KeyMapping keyCaptureExpand;
    private static KeyMapping keyCaptureShrink;

    @Override
    public void onInitializeClient() {
        ClientNetworkHandler.register();
        GhostPreviewRenderer.register();
        SamplePreviewRenderer.register();
        PreviewHudOverlay.register();
        registerKeyMappings();
        registerClientEvents();
    }

    private static void registerKeyMappings() {
        keyOpenBrowser = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.open_browser", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, CONTROLS_CATEGORY));
        keyRotate = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.rotate", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, CONTROLS_CATEGORY));
        keyMirror = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.mirror", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, CONTROLS_CATEGORY));
        keyGridSnap = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.grid_snap", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, CONTROLS_CATEGORY));
        keyPlace = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.place", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, CONTROLS_CATEGORY));
        keyLock = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.lock", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, CONTROLS_CATEGORY));
        keyCancel = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.cancel", InputConstants.Type.KEYBOARD, InputConstants.KEY_X, CONTROLS_CATEGORY));
        keyUndo = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.undo", InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, CONTROLS_CATEGORY));
        keyRedo = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.redo", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, CONTROLS_CATEGORY));
        keyNudgeUp = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.nudge_up", InputConstants.Type.KEYBOARD, InputConstants.KEY_RBRACKET, CONTROLS_CATEGORY));
        keyNudgeDown = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.nudge_down", InputConstants.Type.KEYBOARD, InputConstants.KEY_LBRACKET, CONTROLS_CATEGORY));
        keyNudgeWest = registerPreviewKey("nudge_west", InputConstants.KEY_LEFT);
        keyNudgeEast = registerPreviewKey("nudge_east", InputConstants.KEY_RIGHT);
        keyNudgeNorth = registerPreviewKey("nudge_north", InputConstants.KEY_UP);
        keyNudgeSouth = registerPreviewKey("nudge_south", InputConstants.KEY_DOWN);
        keyLayerMode = registerPreviewKey("layer_mode", InputConstants.KEY_H);
        keyLayerUp = registerPreviewKey("layer_up", InputConstants.KEY_PAGEUP);
        keyLayerDown = registerPreviewKey("layer_down", InputConstants.KEY_PAGEDOWN);
        keyRerollVariation = registerPreviewKey("reroll_variation", InputConstants.KEY_U);
        keyCapturePos = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.capture_pos", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, CONTROLS_CATEGORY));
        keyCaptureExpand = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.capture_expand", InputConstants.Type.KEYBOARD, InputConstants.KEY_EQUALS, CONTROLS_CATEGORY));
        keyCaptureShrink = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples.capture_shrink", InputConstants.Type.KEYBOARD, InputConstants.KEY_MINUS, CONTROLS_CATEGORY));
    }

    private static KeyMapping registerPreviewKey(String action, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.build_samples." + action, InputConstants.Type.KEYBOARD, key, CONTROLS_CATEGORY));
    }

    private static void registerClientEvents() {
        ClientTickEvents.END_CLIENT_TICK.register(BuildSamplesClient::onClientTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            if (mc.gui.screen() instanceof SampleBrowserScreen browser) {
                browser.saveViewStateOnExit();
            }
        });

        ClientHotbarScrollEvents.ALLOW.register((inventory, currentSlot, targetSlot, deltaX, deltaY) -> {
            Minecraft mc = Minecraft.getInstance();
            var state = GhostPreviewState.get();
            if (!state.isPreviewActive() || mc.gui.screen() != null) {
                return true;
            }
            if (isAltDown()) {
                double delta = deltaY != 0.0 ? deltaY : deltaX;
                state.adjustDistance(delta > 0 ? 1.0 : -1.0);
                ClientSampleStore.get().showClientNotice(true, "Preview distance: " + Math.round(state.distance()));
                return false;
            }
            return true;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
            if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && GhostPreviewState.get().isPreviewActive()) {
                triggerPlacement(Minecraft.getInstance());
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && GhostPreviewState.get().isPreviewActive()) {
                triggerPlacement(Minecraft.getInstance());
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }

    private static void onClientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        var state = GhostPreviewState.get();
        state.ensureCaptureDimension(mc.level.dimension());

        while (keyOpenBrowser.consumeClick()) {
            mc.gui.setScreen(new SampleBrowserScreen());
        }

        while (keyUndo.consumeClick()) {
            ClientNetworkHandler.sendHistory(false);
        }

        while (keyRedo.consumeClick()) {
            ClientNetworkHandler.sendHistory(true);
        }

        while (keyCapturePos.consumeClick()) {
            BlockPos target = captureTarget(mc);
            int corner = state.cycleCaptureCorner(target, mc.level.dimension());
            ClientSampleStore.get().showClientNotice(true,
                    "Capture Pos" + corner + " set: " + target.toShortString());
        }

        while (keyCaptureExpand.consumeClick()) {
            state.nudgeCaptureSelection(captureFacing(mc), true);
        }
        while (keyCaptureShrink.consumeClick()) {
            state.nudgeCaptureSelection(captureFacing(mc), false);
        }

        if (!state.isPreviewActive()) {
            drainPreviewKeys();
            return;
        }

        while (keyRotate.consumeClick()) {
            if (state.placementMode() == GhostPreviewState.PlacementMode.SCATTER) {
                continue;
            }
            if (isShiftDown()) {
                state.rotateCounterClockwise();
            } else {
                state.rotateClockwise();
            }
            ClientSampleStore.get().showClientNotice(true,
                    "Rotation: " + GhostPreviewState.rotationLabel(state.rotation()));
        }

        while (keyMirror.consumeClick()) {
            if (state.placementMode() == GhostPreviewState.PlacementMode.SCATTER) {
                continue;
            }
            state.cycleMirror();
            ClientSampleStore.get().showClientNotice(true,
                    "Mirror: " + GhostPreviewState.mirrorLabel(state.mirror()));
        }

        while (keyGridSnap.consumeClick()) {
            state.cycleGridSnap();
            ClientSampleStore.get().showClientNotice(true, "Grid Snap: " + state.gridSnap() + "x");
        }

        while (keyLock.consumeClick()) {
            state.toggleLock();
            ClientSampleStore.get().showClientNotice(true,
                    state.isLocked() ? "Preview position LOCKED" : "Preview position unlocked");
        }

        while (keyNudgeUp.consumeClick()) {
            state.nudgeY(1);
            ClientSampleStore.get().showClientNotice(true, "Y offset: " + formatSigned(state.yOffset()));
        }

        while (keyNudgeDown.consumeClick()) {
            state.nudgeY(-1);
            ClientSampleStore.get().showClientNotice(true, "Y offset: " + formatSigned(state.yOffset()));
        }

        while (keyNudgeWest.consumeClick()) {
            state.nudgeHorizontal(Direction.WEST);
        }
        while (keyNudgeEast.consumeClick()) {
            state.nudgeHorizontal(Direction.EAST);
        }
        while (keyNudgeNorth.consumeClick()) {
            state.nudgeHorizontal(Direction.NORTH);
        }
        while (keyNudgeSouth.consumeClick()) {
            state.nudgeHorizontal(Direction.SOUTH);
        }
        while (keyLayerMode.consumeClick()) {
            state.cycleLayerMode();
        }
        while (keyLayerUp.consumeClick()) {
            state.adjustLayer(1);
        }
        while (keyLayerDown.consumeClick()) {
            state.adjustLayer(-1);
        }
        while (keyRerollVariation.consumeClick()) {
            var mat = state.materials();
            if (!mat.weatheringMode().isEnabled()) {
                mat.setWeatheringMode(dev.buildsamples.swap.WeatheringMode.SUBTLE);
            } else {
                mat.advanceVariationSeed();
            }
            state.invalidateCache();
            ClientSampleStore.get().showClientNotice(true,
                    "Variation: " + mat.weatheringMode().serializedName() + " (#" + mat.variationSeed() + ")");
        }

        while (keyPlace.consumeClick()) {
            triggerPlacement(mc);
        }

        while (keyCancel.consumeClick()) {
            state.cancelPreview();
            ClientSampleStore.get().showClientNotice(true, "Ghost preview exited");
        }
    }

    public static void triggerPlacement(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - lastPlaceAtMs < PLACE_COOLDOWN_MS) {
            return;
        }
        var state = GhostPreviewState.get();
        if (!state.isPreviewActive() || mc.player == null) {
            return;
        }
        lastPlaceAtMs = now;
        if (state.placementMode() != GhostPreviewState.PlacementMode.SINGLE) {
            var payload = state.renderedPlacement(mc.level);
            if (payload != null) {
                ClientNetworkHandler.sendBatchPlacement(payload);
                state.advanceVariationAfterPlacement();
            } else {
                String error = state.batchError();
                ClientSampleStore.get().showClientNotice(false, error == null
                        ? Component.translatable("screen.build_samples.batch.not_ready").getString()
                        : error);
            }
            return;
        }
        BlockPos hitBlock = null;
        var hitFace = (net.minecraft.core.Direction) null;
        if (mc.hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            hitBlock = blockHit.getBlockPos();
            hitFace = blockHit.getDirection();
        }
        BlockPos origin = state.computeOrigin(mc.player.getEyePosition(), mc.player.getLookAngle(), hitBlock, hitFace);
        var sample = state.selectedSample();
        var ruleTokens = state.materials().buildRuleTokens(sample);
        ClientNetworkHandler.sendPlace(sample, state.composition(), state.generatedSpec(), origin, state.rotation(), state.mirror(), ruleTokens);
        state.advanceVariationAfterPlacement();
    }

    private static void drainPreviewKeys() {
        while (keyRotate.consumeClick()) {}
        while (keyMirror.consumeClick()) {}
        while (keyGridSnap.consumeClick()) {}
        while (keyLock.consumeClick()) {}
        while (keyNudgeUp.consumeClick()) {}
        while (keyNudgeDown.consumeClick()) {}
        while (keyNudgeWest.consumeClick()) {}
        while (keyNudgeEast.consumeClick()) {}
        while (keyNudgeNorth.consumeClick()) {}
        while (keyNudgeSouth.consumeClick()) {}
        while (keyLayerMode.consumeClick()) {}
        while (keyLayerUp.consumeClick()) {}
        while (keyLayerDown.consumeClick()) {}
        while (keyRerollVariation.consumeClick()) {}
        while (keyPlace.consumeClick()) {}
        while (keyCancel.consumeClick()) {}
    }

    public static BlockPos captureTarget(Minecraft mc) {
        var player = mc.player;
        var camera = mc.getCameraEntity();
        var hit = (camera == null ? player : camera).pick(player.blockInteractionRange(), 1.0f, false);
        return CaptureSelection.targetBlockOrFeet(hit, player.blockPosition());
    }

    public static Direction captureFacing(Minecraft mc) {
        var camera = mc.getCameraEntity();
        return Direction.orderedByNearest(camera == null ? mc.player : camera)[0];
    }

    public static Component capturePositionKey() {
        return keyCapturePos.getTranslatedKeyMessage();
    }

    public static Component openBrowserKey() {
        return keyOpenBrowser.getTranslatedKeyMessage();
    }

    private static boolean isShiftDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    private static boolean isAltDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(InputConstants.KEY_RALT);
    }

    private static String formatSigned(int value) {
        return value >= 0 ? "+" + value : Integer.toString(value);
    }
}
