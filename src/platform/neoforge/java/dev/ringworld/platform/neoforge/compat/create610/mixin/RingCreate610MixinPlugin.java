package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.RingWorldMod;
import dev.ringworld.platform.neoforge.compat.create610.Create610CompatibilityDecision;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.moddiscovery.ModInfo;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Enables the strict adapter only for the one qualified NeoForge/Create ABI. */
public final class RingCreate610MixinPlugin implements IMixinConfigPlugin {
    private static final List<String> SERVER_TARGETS = List.of(
            "com.simibubi.create.content.contraptions.AbstractContraptionEntity",
            "com.simibubi.create.content.contraptions.glue.SuperGlueEntity",
            "com.simibubi.create.content.contraptions.actors.psi.PortableStorageInterfaceMovement",
            "com.simibubi.create.content.kinetics.RotationPropagator",
            "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity",
            "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorConnectionPacket",
            "com.simibubi.create.content.kinetics.belt.transport.BeltInventory",
            "com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler",
            "com.simibubi.create.content.kinetics.belt.BeltBlockEntity",
            "com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem",
            "com.simibubi.create.api.connectivity.ConnectivityHandler",
            "com.simibubi.create.content.fluids.tank.FluidTankBlockEntity",
            "com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity",
            "com.simibubi.create.content.trains.track.TrackPlacement",
            "com.simibubi.create.content.trains.track.TrackBlockEntity",
            "com.simibubi.create.content.trains.graph.TrackGraphHelper",
            "com.simibubi.create.content.trains.entity.Navigation",
            "com.simibubi.create.content.trains.track.TrackPropagator",
            "com.simibubi.create.content.trains.graph.TrackGraph",
            "com.simibubi.create.content.trains.graph.TrackEdge",
            "com.simibubi.create.content.trains.graph.TrackGraphSync",
            "com.simibubi.create.content.trains.RailwaySavedData",
            "com.simibubi.create.content.trains.graph.TrackGraphSyncPacket",
            "com.simibubi.create.content.trains.track.TrackTargetingBlockItem",
            "com.simibubi.create.content.trains.track.CurvedTrackSelectionPacket",
            "com.simibubi.create.content.trains.entity.Carriage",
            "com.simibubi.create.content.trains.entity.CarriageBogey",
            "com.simibubi.create.content.trains.entity.Carriage$DimensionalCarriageEntity",
            "com.simibubi.create.content.trains.entity.Train");
    private static final List<String> CLIENT_TARGETS = List.of(
            "com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointHandler",
            "com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint",
            "com.simibubi.create.content.kinetics.belt.item.BeltConnectorHandler",
            "com.simibubi.create.content.kinetics.belt.BeltBlockEntity",
            "com.simibubi.create.content.kinetics.belt.BeltRenderer",
            "com.simibubi.create.content.fluids.tank.FluidTankBlockEntity",
            "com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity",
            "com.simibubi.create.content.contraptions.render.ContraptionVisual",
            "com.simibubi.create.content.trains.entity.CarriageContraptionVisual",
            "com.simibubi.create.content.trains.entity.CarriageCouplingRenderer",
            "com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity",
            "com.simibubi.create.content.contraptions.piston.LinearActuatorBlockEntity",
            "com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer",
            "com.simibubi.create.foundation.render.RenderTypes",
            "com.simibubi.create.content.trains.graph.TrackGraphPacket",
            "com.simibubi.create.content.trains.graph.TrackGraphSyncPacket",
            "dev.ringworld.client.ClientRingState",
            "com.simibubi.create.content.trains.track.TrackVisual",
            "com.simibubi.create.content.trains.track.TrackRenderer",
            "com.simibubi.create.content.trains.track.TrackTargetingBlockItem",
            "com.simibubi.create.content.trains.track.TrackTargetingClient");
    private static final List<String> FLYWHEEL_TARGETS = List.of(
            "dev.engine_room.flywheel.impl.visualization.storage.Storage",
            "dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl",
            "dev.engine_room.flywheel.impl.visualization.storage.BlockEntityStorage",
            "dev.engine_room.flywheel.api.visualization.VisualEmbedding");
    private static final List<String> TRACK_VISUAL_DEPENDENCIES = List.of(
            "dev.engine_room.flywheel.api.visual.DynamicVisual",
            "dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual",
            "dev.engine_room.flywheel.lib.instance.TransformedInstance");
    private static final Set<String> CLIENT_MIXINS = Set.of(
            "ArmSelectionMixin", "ArmPointOffsetMixin",
            "BeltConnectorHandlerMixin",
            "BeltBlockEntityClientMixin",
            "BeltCargoPoseMixin",
            "FluidTankBlockEntityClientMixin",
            "ContraptionVisualMixin",
            "CarriageContraptionVisualMixin",
            "CarriageCouplingRendererMixin",
            "GantryContraptionEntityMixin",
            "LinearActuatorBlockEntityMixin",
            "ContraptionEntityRendererMixin",
            "StorageKineticEmbeddingMixin",
            "VisualizationManagerKineticEmbeddingMixin",
            "TrackGraphPacketClientMixin",
            "TrackGraphSyncPacketClientMixin",
            "ClientRingStateTrackGraphMixin",
            "TrackVisualMixin",
            "TrackRendererMixin",
            "TrackTargetingBlockItemClientMixin",
            "TrackTargetingClientMixin");
    // Machinery fixtures predate the optional railway targets, which load lazily.
    private static final Set<String> MACHINE_MIXINS = Set.of(
            "ArmSelectionMixin", "ArmPointOffsetMixin",
            "BeltBlockEntityMixin", "BeltConnectorItemMixin", "ConnectivityHandlerMixin",
            "FluidTankBlockEntityMixin", "BeltConnectorHandlerMixin", "BeltBlockEntityClientMixin",
            "BeltCargoPoseMixin",
            "FluidTankBlockEntityClientMixin", "ContraptionVisualMixin", "StorageKineticEmbeddingMixin",
            "VisualizationManagerKineticEmbeddingMixin", "GantryContraptionEntityMixin",
            "ContraptionEntityRendererMixin");
    private static final Set<String> APPLIED_SERVER_MIXINS = ConcurrentHashMap.newKeySet();
    private static final Set<String> APPLIED_CLIENT_MIXINS = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean UNQUALIFIED_WARNING_EMITTED = new AtomicBoolean();
    private static volatile boolean exactTupleEnabled;

    private static final Set<String> FLYWHEEL_MIXINS = Set.of(
            "StorageKineticEmbeddingMixin", "VisualizationManagerKineticEmbeddingMixin");
    private boolean flywheelEnabled;
    private boolean enabled;

    @Override
    public void onLoad(String mixinPackage) {
        String createVersion = modVersion("create");
        String flywheelVersion = modVersion("flywheel");
        var versionInfo = FMLLoader.versionInfo();
        flywheelEnabled = FMLLoader.getDist() == Dist.CLIENT
                && Create610CompatibilityDecision.matchesFlywheel(
                        versionInfo.mcVersion(), versionInfo.neoForgeVersion(), flywheelVersion);
        if (flywheelEnabled) {
            preflightTargets(FLYWHEEL_TARGETS);
            preflightKineticEmbeddingAbi();
            RingWorldMod.LOGGER.info("Flywheel 1.0.6 world block visual embeddings enabled");
        }
        Create610CompatibilityDecision.Result decision = Create610CompatibilityDecision.evaluate(
                versionInfo.mcVersion(), versionInfo.neoForgeVersion(), createVersion, flywheelVersion);
        if (decision.state() == Create610CompatibilityDecision.State.CREATE_ABSENT) return;
        if (!decision.enabled() && UNQUALIFIED_WARNING_EMITTED.compareAndSet(false, true)) {
            RingWorldMod.LOGGER.warn(
                    "Create compatibility adapter disabled for unqualified tuple {}; exact support requires "
                            + "Minecraft 1.21.1, stable NeoForge 21.1 from 21.1.239, Create 6.0.10, Flywheel 1.0.6",
                    decision.observedTuple());
        }
        if (!decision.enabled()) {
            return;
        }

        preflightTargets(SERVER_TARGETS);
        preflightTrackGraphAbi();
        preflightTrackTargetingServerAbi();
        preflightCarriageRelationshipAbi();
        if (FMLLoader.getDist() == Dist.CLIENT) {
            preflightTargets(CLIENT_TARGETS);
            preflightTargets(TRACK_VISUAL_DEPENDENCIES);
            preflightCarriageVisualAbi();
            preflightCarriageCouplingRendererAbi();
            preflightTrackVisualAbi();
            preflightGantryAbi();
            preflightContraptionOffRenderAbi();
            preflightTrackRendererOffRenderAbi();
            if (Boolean.getBoolean("ringworld.createCompatTrainRenderAudit")) {
                preflightTrackRendererDiagnosticAbi();
            }
            preflightTrackGraphClientAbi();
            preflightTrackTargetingClientAbi();
        }
        enabled = true;
        exactTupleEnabled = true;
        RingWorldMod.LOGGER.info(
                "Create compatibility adapter enabled for Minecraft 1.21.1 / NeoForge " + versionInfo.neoForgeVersion() + " / "
                        + "Create 6.0.10 / Flywheel 1.0.6");
    }

    private static String modVersion(String modId) {
        return FMLLoader.getLoadingModList().getMods().stream()
                .filter(mod -> modId.equals(mod.getModId()))
                .map(ModInfo::getVersion)
                .map(Object::toString)
                .findFirst()
                .orElse(null);
    }

    private static void preflightTargets(List<String> targets) {
        for (String target : targets) {
            try {
                // NeoForge's ModLauncher provider supports only its transformed
                // resource path at this phase. This reads a ClassNode without
                // loading or initializing the optional Create target.
                ClassNode node = MixinService.getService().getBytecodeProvider()
                        .getClassNode(target);
                if (node == null) throw new ClassNotFoundException(target);
            } catch (ClassNotFoundException | IOException exception) {
                throw new IllegalStateException(
                        "Qualified Create compatibility target is missing: " + target, exception);
            }
        }
    }

    private static void preflightKineticEmbeddingAbi() {
        ClassNode storage = classNode(
                "dev.engine_room.flywheel.impl.visualization.storage.Storage");
        requireField(storage, "visuals", "Ljava/util/Map;");
        requireMethod(storage, "add",
                "(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                        + "Ljava/lang/Object;F)V");
        requireMethod(storage, "remove", "(Ljava/lang/Object;)V");
        requireMethod(storage, "invalidate", "()V");
        requireMethod(storage, "lambda$recreateAll$4",
                "(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;F"
                        + "Ljava/lang/Object;Ldev/engine_room/flywheel/api/visual/Visual;)"
                        + "Ldev/engine_room/flywheel/api/visual/Visual;");

        ClassNode manager = classNode(
                "dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl");
        requireField(manager, "level", "Lnet/minecraft/world/level/LevelAccessor;");
        requireField(manager, "blockEntities",
                "Ldev/engine_room/flywheel/impl/visualization/VisualManagerImpl;");
        requireMethod(manager, "render",
                "(Ldev/engine_room/flywheel/api/backend/RenderContext;)V");
        requireInvocation(manager, "render",
                "(Ldev/engine_room/flywheel/api/backend/RenderContext;)V",
                Opcodes.INVOKEINTERFACE,
                "dev/engine_room/flywheel/api/backend/Engine", "render",
                "(Ldev/engine_room/flywheel/api/backend/RenderContext;)V");

    }

    private static void preflightTrackVisualAbi() {
        ClassNode trackVisual = classNode("com.simibubi.create.content.trains.track.TrackVisual");
        requireField(trackVisual, "blockEntity",
                "Lcom/simibubi/create/content/trains/track/TrackBlockEntity;");
        requireField(trackVisual, "pos", "Lnet/minecraft/core/BlockPos;");
        requireField(trackVisual, "visualPos", "Lnet/minecraft/core/BlockPos;");
        MethodNode constructor = requireMethod(trackVisual, "<init>",
                "(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                        + "Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F)V");
        requireInvocationCount(constructor, Opcodes.INVOKEINTERFACE,
                "dev/engine_room/flywheel/api/visualization/VisualizationContext",
                "renderOrigin", "()Lnet/minecraft/core/Vec3i;", 1);
        requireInvocationCount(constructor, Opcodes.INVOKEVIRTUAL, trackVisual.name,
                "collectConnections", "()V", 1);

        MethodNode update = requireMethod(trackVisual, "update", "(F)V");
        requireOpcodeCount(update, Opcodes.RETURN, 2);
        requireInvocationCount(update, Opcodes.INVOKEVIRTUAL, trackVisual.name,
                "_delete", "()V", 1);
        requireInvocationCount(update, Opcodes.INVOKEVIRTUAL, trackVisual.name,
                "collectConnections", "()V", 1);
        requireMethod(trackVisual, "_delete", "()V");
        requireMethod(trackVisual, "collectCrumblingInstances", "(Ljava/util/function/Consumer;)V");

        ClassNode bezierVisual = classNode(
                "com.simibubi.create.content.trains.track.TrackVisual$BezierTrackVisual");
        MethodNode bezierConstructor = requireMethod(bezierVisual, "<init>",
                "(Lcom/simibubi/create/content/trains/track/TrackVisual;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;)V");
        requireFieldAccessCount(bezierConstructor, Opcodes.GETFIELD, trackVisual.name,
                "visualPos", "Lnet/minecraft/core/BlockPos;", 1);
        requireInvocationCount(bezierConstructor, Opcodes.INVOKEINTERFACE,
                "dev/engine_room/flywheel/api/instance/Instancer", "createInstances",
                "([Ldev/engine_room/flywheel/api/instance/Instance;)V", 3);

        ClassNode transformed = classNode(
                "dev.engine_room.flywheel.lib.instance.TransformedInstance");
        requireField(transformed, "pose", "Lorg/joml/Matrix4f;");
        requireMethod(transformed, "setTransform",
                "(Lorg/joml/Matrix4fc;)Ldev/engine_room/flywheel/lib/instance/TransformedInstance;");

        ClassNode storage = classNode(
                "dev.engine_room.flywheel.impl.visualization.storage.Storage");
        MethodNode setup = requireMethod(storage, "setup",
                "(Ldev/engine_room/flywheel/api/visual/Visual;F)V");
        requireOpcodeCount(setup, Opcodes.INSTANCEOF, 7);
        requireFieldAccessCount(setup, Opcodes.GETFIELD, storage.name,
                "simpleDynamicVisuals", "Ljava/util/List;", 1);
    }

    private static void preflightGantryAbi() {
        String owner = "com/simibubi/create/content/contraptions/gantry/"
                + "GantryContraptionEntity";
        String packet = "Lcom/simibubi/create/content/contraptions/gantry/"
                + "GantryContraptionUpdatePacket;";
        ClassNode gantry = classNode(owner.replace('/', '.'));
        requireField(gantry, "movementAxis", "Lnet/minecraft/core/Direction;");
        requireField(gantry, "clientOffsetDiff", "D");
        MethodNode handler = requireMethod(gantry, "handlePacket", "(" + packet + ")V");
        AbstractInsnNode coord = requireSoleInvocation(handler, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/contraptions/gantry/GantryContraptionUpdatePacket",
                "coord", "()D");
        AbstractInsnNode axis = requireSoleInvocation(handler, Opcodes.INVOKEVIRTUAL,
                owner, "getAxisCoord", "()D");
        AbstractInsnNode subtract = requireSoleOpcode(handler, Opcodes.DSUB);
        AbstractInsnNode write = requireSoleFieldAccess(handler, Opcodes.PUTFIELD,
                owner, "clientOffsetDiff", "D");
        requireOrderedShape(gantry.name, "handler coord-axis-subtract-write",
                coord, axis, subtract, write);

        MethodNode tick = requireMethod(gantry, "tickContraption", "()V");
        AbstractInsnNode read = requireSoleFieldAccess(tick, Opcodes.GETFIELD,
                owner, "clientOffsetDiff", "D");
        AbstractInsnNode constant = nextExecutable(read);
        AbstractInsnNode multiply = nextExecutable(constant);
        AbstractInsnNode decayWrite = nextExecutable(multiply);
        if (!(constant instanceof LdcInsnNode ldc)
                || !(ldc.cst instanceof Double value)
                || Double.compare(value, 0.75D) != 0
                || multiply == null || multiply.getOpcode() != Opcodes.DMUL
                || !(decayWrite instanceof FieldInsnNode field)
                || decayWrite.getOpcode() != Opcodes.PUTFIELD
                || !field.owner.equals(owner) || !field.name.equals("clientOffsetDiff")
                || !field.desc.equals("D")) {
            throw abiDrift(gantry.name, "instruction shape",
                    "clientOffsetDiff GETFIELD; 0.75D; DMUL; clientOffsetDiff PUTFIELD", 0);
        }
        requireSoleFieldAccess(tick, Opcodes.PUTFIELD,
                owner, "clientOffsetDiff", "D");
    }

    private static void preflightContraptionOffRenderAbi() {
        String rendererOwner = "com/simibubi/create/content/contraptions/render/"
                + "ContraptionEntityRenderer";
        String renderDescriptor = "(Lcom/simibubi/create/content/contraptions/"
                + "AbstractContraptionEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
        MethodNode render = requireMethod(
                classNode(rendererOwner.replace('/', '.')), "render", renderDescriptor);
        AbstractInsnNode supports = requireSoleInvocation(render, Opcodes.INVOKESTATIC,
                "dev/engine_room/flywheel/api/visualization/VisualizationManager",
                "supportsVisualization", "(Lnet/minecraft/world/level/LevelAccessor;)Z");
        AbstractInsnNode branch = nextExecutable(supports);
        AbstractInsnNode layers = requireSoleInvocation(render, Opcodes.INVOKESTATIC,
                "net/minecraft/client/renderer/RenderType", "chunkBufferLayers",
                "()Ljava/util/List;");
        AbstractInsnNode sink = requireSoleInvocation(render, Opcodes.INVOKEINTERFACE,
                "net/minecraft/client/renderer/MultiBufferSource", "getBuffer",
                "(Lnet/minecraft/client/renderer/RenderType;)"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;");
        AbstractInsnNode renderInto = requireSoleInvocation(render, Opcodes.INVOKEINTERFACE,
                "net/createmod/catnip/render/SuperByteBuffer", "renderInto",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V");
        if (!(branch instanceof JumpInsnNode jump) || branch.getOpcode() != Opcodes.IFNE
                || !appearsBefore(renderInto, jump.label)) {
            throw abiDrift(rendererOwner, "instruction shape",
                    "supportsVisualization IFNE over OFF layer sink", 0);
        }
        requireOrderedShape(rendererOwner, "OFF supports-layers-sink-renderInto",
                supports, layers, sink, renderInto);

        ClassNode renderTypes = classNode(
                "com.simibubi.create.foundation.render.RenderTypes");
        String factoryDescriptor = "()Lnet/minecraft/client/renderer/RenderType;";
        requireMethod(renderTypes, "entitySolidBlockMipped", factoryDescriptor);
        requireMethod(renderTypes, "entityCutoutBlockMipped", factoryDescriptor);
    }

    private static void preflightTrackRendererDiagnosticAbi() {
        ClassNode renderer = classNode(
                "com.simibubi.create.content.trains.track.TrackRenderer");
        String renderSafeDescriptor =
                "(Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F"
                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
        MethodNode renderSafe = requireMethod(renderer, "renderSafe", renderSafeDescriptor);
        requireInvocationCount(renderSafe, Opcodes.INVOKESTATIC,
                "dev/engine_room/flywheel/api/visualization/VisualizationManager",
                "supportsVisualization", "(Lnet/minecraft/world/level/LevelAccessor;)Z", 1);
        requireInvocationCount(renderSafe, Opcodes.INVOKEINTERFACE,
                "net/minecraft/client/renderer/MultiBufferSource", "getBuffer",
                "(Lnet/minecraft/client/renderer/RenderType;)"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;", 1);
        MethodNode renderBezier = requireMethod(renderer, "renderBezierTurn",
                "(Lnet/minecraft/world/level/Level;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V");
        requireInvocationCount(renderBezier, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/track/BezierConnection",
                "isPrimary", "()Z", 1);
        requireInvocationCount(renderBezier, Opcodes.INVOKEINTERFACE,
                "net/createmod/catnip/render/SuperByteBuffer", "renderInto",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", 2);
    }

    private static void preflightTrackRendererOffRenderAbi() {
        String rendererOwner = "com/simibubi/create/content/trains/track/TrackRenderer";
        ClassNode renderer = classNode(rendererOwner.replace('/', '.'));
        String renderSafeDescriptor =
                "(Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F"
                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
        MethodNode renderSafe = requireMethod(renderer, "renderSafe", renderSafeDescriptor);
        AbstractInsnNode supports = requireSoleInvocation(renderSafe, Opcodes.INVOKESTATIC,
                "dev/engine_room/flywheel/api/visualization/VisualizationManager",
                "supportsVisualization", "(Lnet/minecraft/world/level/LevelAccessor;)Z");
        AbstractInsnNode branch = nextExecutable(supports);
        AbstractInsnNode source = requireSoleInvocation(renderSafe, Opcodes.INVOKESTATIC,
                "net/minecraft/client/renderer/RenderType", "cutoutMipped",
                "()Lnet/minecraft/client/renderer/RenderType;");
        AbstractInsnNode sink = requireSoleInvocation(renderSafe, Opcodes.INVOKEINTERFACE,
                "net/minecraft/client/renderer/MultiBufferSource", "getBuffer",
                "(Lnet/minecraft/client/renderer/RenderType;)"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;");
        AbstractInsnNode values = requireSoleInvocation(renderSafe, Opcodes.INVOKEINTERFACE,
                "java/util/Map", "values", "()Ljava/util/Collection;");
        AbstractInsnNode forEach = requireSoleInvocation(renderSafe, Opcodes.INVOKEINTERFACE,
                "java/util/Collection", "forEach", "(Ljava/util/function/Consumer;)V");
        AbstractInsnNode earlyReturn = nextExecutable(branch);
        if (!(branch instanceof JumpInsnNode jump) || branch.getOpcode() != Opcodes.IFEQ
                || earlyReturn == null || earlyReturn.getOpcode() != Opcodes.RETURN
                || !appearsBefore(jump.label, source)) {
            throw abiDrift(rendererOwner, "instruction shape",
                    "supportsVisualization IFEQ to sole OFF cutout-mipped sink", 0);
        }
        requireOrderedShape(rendererOwner, "OFF supports-source-sink-values-forEach",
                supports, source, sink, values, forEach);

        MethodNode renderBezier = requireMethod(renderer, "renderBezierTurn",
                "(Lnet/minecraft/world/level/Level;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V");
        requireInvocationCount(renderBezier, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/track/BezierConnection",
                "isPrimary", "()Z", 1);
        requireInvocationCount(renderBezier, Opcodes.INVOKEINTERFACE,
                "net/createmod/catnip/render/SuperByteBuffer", "renderInto",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", 2);

    }

    private static void preflightTrackTargetingServerAbi() {
        String itemOwner = "com/simibubi/create/content/trains/track/TrackTargetingBlockItem";
        ClassNode item = classNode(itemOwner.replace('/', '.'));
        MethodNode useOn = requireMethod(item, "useOn",
                "(Lnet/minecraft/world/item/context/UseOnContext;)"
                        + "Lnet/minecraft/world/InteractionResult;");
        requireInvocationCount(useOn, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/core/BlockPos", "closerThan",
                "(Lnet/minecraft/core/Vec3i;D)Z", 1);
        requireInvocationCount(useOn, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/core/BlockPos", "subtract",
                "(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/core/BlockPos;", 2);
        String packetOwner =
                "com/simibubi/create/content/trains/track/CurvedTrackSelectionPacket";
        ClassNode packet = classNode(packetOwner.replace('/', '.'));
        if (!"com/simibubi/create/foundation/networking/BlockEntityConfigurationPacket"
                .equals(packet.superName)) {
            throw abiDrift(packetOwner, "superclass", packet.superName, 0);
        }
        requireField(packet, "targetPos", "Lnet/minecraft/core/BlockPos;");
        requireField(packet, "front", "Z");
        requireField(packet, "segment", "I");
        requireField(packet, "slot", "I");
        requireMethod(packet, "<init>",
                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;ZII)V");
        MethodNode apply = requireMethod(packet, "applySettings",
                "(Lnet/minecraft/server/level/ServerPlayer;"
                        + "Lcom/simibubi/create/content/trains/track/TrackBlockEntity;)V");
        requireFieldAccessCount(apply, Opcodes.GETFIELD, packetOwner,
                "pos", "Lnet/minecraft/core/BlockPos;", 5);
        requireFieldAccessCount(apply, Opcodes.GETFIELD, packetOwner,
                "targetPos", "Lnet/minecraft/core/BlockPos;", 1);
        requireInvocationCount(apply, Opcodes.INVOKESTATIC, itemOwner,
                "withGraphLocation", "(Lnet/minecraft/world/level/Level;"
                        + "Lnet/minecraft/core/BlockPos;Z"
                        + "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;"
                        + "Lcom/simibubi/create/content/trains/graph/EdgePointType;"
                        + "Ljava/util/function/BiConsumer;)V", 1);
    }

    private static void preflightTrackTargetingClientAbi() {
        String itemOwner = "com/simibubi/create/content/trains/track/TrackTargetingBlockItem";
        ClassNode item = classNode(itemOwner.replace('/', '.'));
        MethodNode useOnCurve = requireMethod(item, "useOnCurve",
                "(Lcom/simibubi/create/content/trains/track/"
                        + "TrackBlockOutline$BezierPointSelection;"
                        + "Lnet/minecraft/world/item/ItemStack;)Z");
        requireInvocationCount(useOnCurve, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/track/CurvedTrackSelectionPacket",
                "<init>", "(Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/core/BlockPos;ZII)V", 1);

        String owner = "com/simibubi/create/content/trains/track/TrackTargetingClient";
        ClassNode client = classNode(owner.replace('/', '.'));
        requireField(client, "lastHovered", "Lnet/minecraft/core/BlockPos;");
        requireField(client, "lastHoveredBezierSegment",
                "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;");
        MethodNode tick = requireMethod(client, "clientTick", "()V");
        requireInvocationCount(tick, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/item/ItemStack", "get",
                "(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;", 2);
        requireInvocationCount(tick, Opcodes.INVOKESTATIC,
                "com/simibubi/create/content/trains/track/TrackTargetingBlockItem",
                "withGraphLocation", "(Lnet/minecraft/world/level/Level;"
                        + "Lnet/minecraft/core/BlockPos;Z"
                        + "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;"
                        + "Lcom/simibubi/create/content/trains/graph/EdgePointType;"
                        + "Ljava/util/function/BiConsumer;)V", 1);
        MethodNode render = requireMethod(client, "render",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/createmod/catnip/render/SuperRenderTypeBuffer;"
                        + "Lnet/minecraft/world/phys/Vec3;)V");
        requireFieldAccessCount(render, Opcodes.GETSTATIC, owner,
                "lastHovered", "Lnet/minecraft/core/BlockPos;", 1);
        requireInvocationCount(render, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "subtract",
                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;", 1);
    }

    private static void preflightCarriageRelationshipAbi() {
        ClassNode carriage = classNode("com.simibubi.create.content.trains.entity.Carriage");
        requireInvocationCount(requireMethod(carriage, "getAnchorDiff", "()D"),
                Opcodes.INVOKEVIRTUAL, "net/minecraft/world/phys/Vec3", "distanceTo",
                "(Lnet/minecraft/world/phys/Vec3;)D", 1);
        ClassNode bogey = classNode(
                "com.simibubi.create.content.trains.entity.CarriageBogey");
        requireField(bogey, "carriage",
                "Lcom/simibubi/create/content/trains/entity/Carriage;");
        requireMethod(bogey, "getDimension", "()Lnet/minecraft/resources/ResourceKey;");
        MethodNode angles = requireMethod(bogey, "updateAngles",
                "(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;D)V");
        requireInvocationCount(angles, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/entity/TravellingPoint", "getPosition",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;", 2);
        requireFieldAccessCount(angles, Opcodes.GETFIELD, "net/minecraft/world/phys/Vec3", "x", "D", 2);
        MethodNode stress = requireMethod(bogey, "getStress", "()D");
        requireInvocationCount(stress, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "distanceTo",
                "(Lnet/minecraft/world/phys/Vec3;)D", 1);
        MethodNode anchor = requireMethod(bogey, "getAnchorPosition",
                "(Z)Lnet/minecraft/world/phys/Vec3;");
        AbstractInsnNode add = requireSoleInvocation(anchor, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "add",
                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;");
        AbstractInsnNode scale = requireSoleInvocation(anchor, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "scale",
                "(D)Lnet/minecraft/world/phys/Vec3;");
        requireOrderedShape(bogey.name, "bogey anchor add then native half scale", add, scale);

        ClassNode dimensional = classNode(
                "com.simibubi.create.content.trains.entity.Carriage$DimensionalCarriageEntity");
        requireField(dimensional, "this$0",
                "Lcom/simibubi/create/content/trains/entity/Carriage;");
        MethodNode align = requireMethod(dimensional, "alignEntity",
                "(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;)V");
        requireInvocationCount(align, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/entity/CarriageContraptionEntity",
                "setPos", "(Lnet/minecraft/world/phys/Vec3;)V", 1);
        AbstractInsnNode first = requireSoleInvocation(align, Opcodes.INVOKEVIRTUAL,
                "net/createmod/catnip/data/Couple", "getFirst", "()Ljava/lang/Object;");
        AbstractInsnNode second = requireSoleInvocation(align, Opcodes.INVOKEVIRTUAL,
                "net/createmod/catnip/data/Couple", "getSecond", "()Ljava/lang/Object;");
        requireOrderedShape(dimensional.name, "rotation anchor first then second", first, second);
        requireFieldAccessCount(align, Opcodes.GETFIELD,
                "net/minecraft/world/phys/Vec3", "x", "D", 2);
        requireFieldAccessCount(align, Opcodes.GETFIELD,
                "net/minecraft/world/phys/Vec3", "y", "D", 2);
        requireFieldAccessCount(align, Opcodes.GETFIELD,
                "net/minecraft/world/phys/Vec3", "z", "D", 2);

        ClassNode train = classNode("com.simibubi.create.content.trains.entity.Train");
        requireField(train, "graph",
                "Lcom/simibubi/create/content/trains/graph/TrackGraph;");
        MethodNode tick = requireMethod(train, "tick",
                "(Lnet/minecraft/world/level/Level;)V");
        requireInvocationCount(tick, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "distanceToSqr",
                "(Lnet/minecraft/world/phys/Vec3;)D", 1);
    }

    private static void preflightCarriageVisualAbi() {
        String owner = "com/simibubi/create/content/trains/entity/CarriageContraptionVisual";
        ClassNode visual = classNode(owner.replace('/', '.'));
        MethodNode constructor = requireMethod(visual, "<init>",
                "(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                        + "Lcom/simibubi/create/content/trains/entity/"
                        + "CarriageContraptionEntity;F)V");
        requireInvocationCount(constructor, Opcodes.INVOKEVIRTUAL,
                owner, "animate", "(F)V", 1);

        MethodNode check = requireMethod(visual, "checkCarriage", "(F)Z");
        requireField(visual, "numBogeys", "I");
        requireField(visual, "bogeys",
                "[Lcom/simibubi/create/content/trains/entity/CarriageBogey;");
        requireField(visual, "visuals",
                "[Lcom/simibubi/create/content/trains/bogey/BogeyVisual;");
        requireFieldAccessCount(check, Opcodes.GETFIELD, owner,
                "visualizationContext",
                "Ldev/engine_room/flywheel/api/visualization/VisualizationContext;", 1);
        requireInvocationCount(check, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/bogey/BogeyStyle", "createVisual",
                "(Lcom/simibubi/create/content/trains/bogey/BogeySizes$BogeySize;"
                        + "Ldev/engine_room/flywheel/api/visualization/VisualizationContext;FZ)"
                        + "Lcom/simibubi/create/content/trains/bogey/BogeyVisual;", 1);

        MethodNode beginFrame = requireMethod(visual, "beginFrame",
                "(Ldev/engine_room/flywheel/api/visual/DynamicVisual$Context;)V");
        AbstractInsnNode parentFrame = requireSoleInvocation(beginFrame, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/contraptions/render/ContraptionVisual",
                "beginFrame",
                "(Ldev/engine_room/flywheel/api/visual/DynamicVisual$Context;)V");
        AbstractInsnNode animate = requireSoleInvocation(beginFrame, Opcodes.INVOKEVIRTUAL,
                owner, "animate", "(F)V");
        requireOrderedShape(owner, "parent embedding before native bogey animation",
                parentFrame, animate);

        ClassNode carriageBogey = classNode(
                "com.simibubi.create.content.trains.entity.CarriageBogey");
        requireField(carriageBogey, "isLeading", "Z");
        requireMethod(carriageBogey, "updateCouplingAnchor",
                "(Lnet/minecraft/world/phys/Vec3;FFIFZ)V");
        requireMethod(classNode("com.simibubi.create.content.trains.bogey.BogeyVisual"),
                "updateLight", "(I)V");
        requireMethod(classNode("com.simibubi.create.content.trains.entity."
                        + "CarriageContraptionEntityRenderer"),
                "getBogeyLightCoords",
                "(Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;"
                        + "Lcom/simibubi/create/content/trains/entity/CarriageBogey;F)I");

        MethodNode delete = requireMethod(visual, "_delete", "()V");
        AbstractInsnNode parentDelete = requireSoleInvocation(delete, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/contraptions/render/ContraptionVisual",
                "_delete", "()V");
        AbstractInsnNode bogeyDelete = requireSoleInvocation(delete, Opcodes.INVOKEINTERFACE,
                "com/simibubi/create/content/trains/bogey/BogeyVisual", "delete", "()V");
        requireOrderedShape(owner, "native parent then bogey deletion", parentDelete, bogeyDelete);

        String standardOwner = "com/simibubi/create/content/trains/bogey/StandardBogeyVisual";
        ClassNode standard = classNode(standardOwner.replace('/', '.'));
        MethodNode standardCollect = requireMethod(standard, "collectCrumblingInstances",
                "(Ljava/util/function/Consumer;)V");
        requireInvocationCount(standardCollect, Opcodes.INVOKEINTERFACE,
                "java/util/function/Consumer", "accept", "(Ljava/lang/Object;)V", 2);

        ClassNode small = classNode(
                "com.simibubi.create.content.trains.bogey.StandardBogeyVisual$Small");
        MethodNode smallCollect = requireMethod(small, "collectCrumblingInstances",
                "(Ljava/util/function/Consumer;)V");
        requireInvocationCount(smallCollect, Opcodes.INVOKESPECIAL,
                standardOwner, "collectCrumblingInstances",
                "(Ljava/util/function/Consumer;)V", 1);
        requireInvocationCount(smallCollect, Opcodes.INVOKEINTERFACE,
                "java/util/function/Consumer", "accept", "(Ljava/lang/Object;)V", 3);
    }

    private static void preflightCarriageCouplingRendererAbi() {
        String owner = "com/simibubi/create/content/trains/entity/CarriageCouplingRenderer";
        ClassNode renderer = classNode(owner.replace('/', '.'));
        MethodNode render = requireMethod(renderer, "renderAll",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/minecraft/client/renderer/MultiBufferSource;"
                        + "Lnet/minecraft/world/phys/Vec3;)V");
        AbstractInsnNode first = requireSoleInvocation(render, Opcodes.INVOKEVIRTUAL,
                "net/createmod/catnip/data/Couple", "getSecond", "()Ljava/lang/Object;");
        AbstractInsnNode second = requireSoleInvocation(render, Opcodes.INVOKEVIRTUAL,
                "net/createmod/catnip/data/Couple", "getFirst", "()Ljava/lang/Object;");
        AbstractInsnNode visibility = requireSoleInvocation(render, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "closerThan",
                "(Lnet/minecraft/core/Position;D)Z");
        AbstractInsnNode stretch = requireSoleInvocation(render, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "distanceTo",
                "(Lnet/minecraft/world/phys/Vec3;)D");
        requireInvocationCount(render, Opcodes.INVOKESTATIC,
                "net/minecraft/client/renderer/RenderType", "solid",
                "()Lnet/minecraft/client/renderer/RenderType;", 1);
        requireInvocationCount(render, Opcodes.INVOKEINTERFACE,
                "net/minecraft/client/renderer/MultiBufferSource", "getBuffer",
                "(Lnet/minecraft/client/renderer/RenderType;)"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;", 1);
        requireInvocationCount(render, Opcodes.INVOKESTATIC, owner, "getPackedLightCoords",
                "(Lnet/minecraft/world/entity/Entity;F)I", 2);
        AbstractInsnNode head = requireSoleInvocation(render, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "add",
                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;");
        requireOrderedShape(owner, "coupling anchors before native visibility, stretch and second head",
                first, second, visibility, stretch, head);
    }

    private static void preflightTrackGraphAbi() {
        ClassNode placement = classNode(
                "com.simibubi.create.content.trains.track.TrackPlacement");
        MethodNode tryConnect = requireMethod(placement, "tryConnect",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/"
                        + "BlockState;Lnet/minecraft/world/item/ItemStack;ZZ)"
                        + "Lcom/simibubi/create/content/trains/track/"
                        + "TrackPlacement$PlacementInfo;");
        requireInvocationCount(tryConnect, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/item/ItemStack", "get",
                "(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;", 1);
        MethodNode placeTracks = requireMethod(placement, "placeTracks",
                "(Lnet/minecraft/world/level/Level;Lcom/simibubi/create/content/trains/track/"
                        + "TrackPlacement$PlacementInfo;Lnet/minecraft/world/level/block/state/"
                        + "BlockState;Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Z)"
                        + "Lcom/simibubi/create/content/trains/track/"
                        + "TrackPlacement$PlacementInfo;");
        requireFieldAccessCount(placeTracks, Opcodes.GETFIELD,
                "com/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo",
                "pos1", "Lnet/minecraft/core/BlockPos;", 1);
        requireFieldAccessCount(placeTracks, Opcodes.GETFIELD,
                "com/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo",
                "pos2", "Lnet/minecraft/core/BlockPos;", 1);

        ClassNode trackBlockEntity = classNode(
                "com.simibubi.create.content.trains.track.TrackBlockEntity");
        requireField(trackBlockEntity, "connections", "Ljava/util/Map;");
        requireMethod(trackBlockEntity, "read",
                "(Lnet/minecraft/nbt/CompoundTag;"
                        + "Lnet/minecraft/core/HolderLookup$Provider;Z)V");
        requireMethod(trackBlockEntity, "addConnection",
                "(Lcom/simibubi/create/content/trains/track/BezierConnection;)V");
        requireMethod(trackBlockEntity, "writeTurns",
                "(Lnet/minecraft/nbt/CompoundTag;Z)V");
        requireMethod(trackBlockEntity, "initialize", "()V");
        requireMethod(trackBlockEntity, "lazyTick", "()V");
        requireOpcodeCount(requireMethod(trackBlockEntity, "invalidate", "()V"),
                Opcodes.RETURN, 1);
        requireOpcodeCount(requireMethod(trackBlockEntity, "remove", "()V"),
                Opcodes.RETURN, 2);

        ClassNode graphHelper = classNode(
                "com.simibubi.create.content.trains.graph.TrackGraphHelper");
        MethodNode graphLocation = requireMethod(graphHelper, "getGraphLocationAt",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/core/Direction$AxisDirection;"
                        + "Lnet/minecraft/world/phys/Vec3;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;");
        requireInvocationCount(graphLocation, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/phys/Vec3", "distanceTo",
                "(Lnet/minecraft/world/phys/Vec3;)D", 1);
        MethodNode bezierGraphLocation = requireMethod(graphHelper, "getBezierGraphLocationAt",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/core/Direction$AxisDirection;"
                        + "Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;");
        AbstractInsnNode getBlockEntity = requireSoleInvocation(
                bezierGraphLocation, Opcodes.INVOKEVIRTUAL,
                "net/minecraft/world/level/Level", "getBlockEntity",
                "(Lnet/minecraft/core/BlockPos;)"
                        + "Lnet/minecraft/world/level/block/entity/BlockEntity;");
        AbstractInsnNode getConnections = requireSoleInvocation(
                bezierGraphLocation, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/track/TrackBlockEntity",
                "getConnections", "()Ljava/util/Map;");
        AbstractInsnNode curveTarget = requireSoleInvocation(
                bezierGraphLocation, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/track/BezierTrackPointLocation",
                "curveTarget", "()Lnet/minecraft/core/BlockPos;");
        requireInvocationCount(bezierGraphLocation, Opcodes.INVOKEINTERFACE,
                "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", 2);
        AbstractInsnNode connectionLookup = nextExecutable(curveTarget);
        if (!(connectionLookup instanceof MethodInsnNode invocation)
                || invocation.getOpcode() != Opcodes.INVOKEINTERFACE
                || !invocation.owner.equals("java/util/Map")
                || !invocation.name.equals("get")
                || !invocation.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;")) {
            throw abiDrift(graphHelper.name, "instruction shape",
                    "Bezier curveTarget immediately consumed by Map.get", 0);
        }
        requireOrderedShape(graphHelper.name, "Bezier connection lookup",
                getBlockEntity, getConnections, curveTarget, connectionLookup);

        ClassNode navigation = classNode(
                "com.simibubi.create.content.trains.entity.Navigation");
        MethodNode navigationSearch = requireMethod(navigation, "search",
                "(DDZLjava/util/ArrayList;"
                        + "Lcom/simibubi/create/content/trains/entity/Navigation$StationTest;)V");
        requireFieldAccessCount(navigationSearch, Opcodes.GETFIELD,
                "com/simibubi/create/content/trains/station/GlobalStation", "edgeLocation",
                "Lnet/createmod/catnip/data/Couple;", 1);
        requireInvocationCount(navigationSearch, Opcodes.INVOKESTATIC,
                "java/lang/Math", "abs", "(D)D", 3);
        requireInvocationCount(navigationSearch, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/entity/Navigation$FrontierEntry", "<init>",
                "(Lcom/simibubi/create/content/trains/entity/Navigation;DI"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)V", 1);
        requireInvocationCount(navigationSearch, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/entity/Navigation$FrontierEntry", "<init>",
                "(Lcom/simibubi/create/content/trains/entity/Navigation;DIDZ"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)V", 1);

        ClassNode propagator = classNode(
                "com.simibubi.create.content.trains.track.TrackPropagator");
        requireMethod(propagator, "onRailAdded",
                "(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraph;");
        requireMethod(propagator, "onRailRemoved",
                "(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;)V");

        ClassNode graph = classNode("com.simibubi.create.content.trains.graph.TrackGraph");
        requireField(graph, "netId", "I");
        requireField(graph, "nodes", "Ljava/util/Map;");
        requireField(graph, "connectionsByNode", "Ljava/util/Map;");
        requireMethod(graph, "<init>", "()V");
        requireMethod(graph, "<init>", "(Ljava/util/UUID;)V");
        requireMethod(graph, "locateNode",
                "(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;");
        MethodNode create = requireMethod(graph, "createNodeIfAbsent",
                "(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation$DiscoveredLocation;)Z");
        requireInvocationCount(create, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/graph/TrackNode", "<init>",
                "(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;I"
                        + "Lnet/minecraft/world/phys/Vec3;)V", 1);
        requireInvocationCount(create, Opcodes.INVOKEINTERFACE, "java/util/Map", "get",
                "(Ljava/lang/Object;)Ljava/lang/Object;", 1);
        requireMethod(graph, "loadNode",
                "(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;I"
                        + "Lnet/minecraft/world/phys/Vec3;)V");
        requireMethod(graph, "addNode",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;)V");
        requireMethod(graph, "addNodeIfAbsent",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;)Z");
        requireMethod(graph, "removeNode",
                "(Lnet/minecraft/world/level/LevelAccessor;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;)Z");
        MethodNode connect = requireMethod(graph, "connectNodes",
                "(Lnet/minecraft/world/level/LevelAccessor;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation$DiscoveredLocation;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation$DiscoveredLocation;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;)V");
        requireInvocationCount(connect, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/graph/TrackEdge", "<init>",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                        + "Lcom/simibubi/create/content/trains/track/TrackMaterial;)V", 2);
        requireInvocationCount(connect, Opcodes.INVOKEVIRTUAL, graph.name, "putConnection",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)Z", 2);
        requireMethod(graph, "putConnection",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)Z");
        requireMethod(graph, "transferAll",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;)V");
        requireMethod(graph, "transfer",
                "(Lnet/minecraft/world/level/LevelAccessor;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraph;)V");

        ClassNode edge = classNode("com.simibubi.create.content.trains.graph.TrackEdge");
        requireField(edge, "node1", "Lcom/simibubi/create/content/trains/graph/TrackNode;");
        requireField(edge, "node2", "Lcom/simibubi/create/content/trains/graph/TrackNode;");
        requireField(edge, "turn", "Lcom/simibubi/create/content/trains/track/BezierConnection;");
        requireMethod(edge, "<init>",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                        + "Lcom/simibubi/create/content/trains/track/TrackMaterial;)V");
        requireMethod(edge, "getLength", "()D");
        requireMethod(edge, "getPosition",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;D)"
                        + "Lnet/minecraft/world/phys/Vec3;");
        MethodNode intersection = requireMethod(edge, "getIntersection",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;)"
                        + "Ljava/util/Collection;");
        requireInvocationCount(intersection, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/graph/TrackNodeLocation", "getLocation",
                "()Lnet/minecraft/world/phys/Vec3;", 4);
        requireInvocationCount(intersection, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/track/BezierConnection", "getBounds",
                "()Lnet/minecraft/world/phys/AABB;", 2);
        requireInvocationCount(intersection, Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/graph/TrackEdge", "getPosition",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;D)"
                        + "Lnet/minecraft/world/phys/Vec3;", 3);
        requireInvocationCount(intersection, Opcodes.INVOKESTATIC,
                "net/createmod/catnip/math/VecHelper", "intersectRanged",
                "(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;"
                        + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;"
                        + "Lnet/minecraft/core/Direction$Axis;)[D", 3);
        requireMethod(edge, "write",
                "(Lcom/simibubi/create/content/trains/graph/DimensionPalette;)"
                        + "Lnet/minecraft/nbt/CompoundTag;");
        requireMethod(edge, "read",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lnet/minecraft/nbt/CompoundTag;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                        + "Lcom/simibubi/create/content/trains/graph/DimensionPalette;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;");

        ClassNode saved = classNode("com.simibubi.create.content.trains.RailwaySavedData");
        requireMethod(saved, "<init>", "()V");
        requireMethod(saved, "load",
                "(Lnet/minecraft/server/MinecraftServer;)"
                        + "Lcom/simibubi/create/content/trains/RailwaySavedData;");
        requireMethod(saved, "load",
                "(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)"
                        + "Lcom/simibubi/create/content/trains/RailwaySavedData;");
        requireMethod(saved, "save",
                "(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)"
                        + "Lnet/minecraft/nbt/CompoundTag;");

        ClassNode packet = classNode(
                "com.simibubi.create.content.trains.graph.TrackGraphSyncPacket");
        requireField(packet, "addedNodes", "Ljava/util/Map;");
        requireField(packet, "addedEdges", "Ljava/util/List;");
        requireField(packet, "fullWipe", "Z");
        requireField(packet, "splitSubGraphs", "Ljava/util/Map;");
        requireMethod(packet, "<init>", "(Ljava/util/UUID;I)V");
        requireMethod(packet, "<init>", "(Lnet/minecraft/network/FriendlyByteBuf;)V");
        requireMethod(packet, "write", "(Lnet/minecraft/network/FriendlyByteBuf;)V");
        MethodNode handle = requireMethod(packet, "handle",
                "(Lcom/simibubi/create/content/trains/GlobalRailwayManager;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraph;)V");
        requireInvocationCount(handle, Opcodes.INVOKESPECIAL,
                "com/simibubi/create/content/trains/graph/TrackEdge", "<init>",
                "(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/track/BezierConnection;"
                        + "Lcom/simibubi/create/content/trains/track/TrackMaterial;)V", 1);
        requireOpcodeCount(requireMethod(packet, "<init>",
                        "(Lnet/minecraft/network/FriendlyByteBuf;)V"),
                Opcodes.RETURN, 2);
        requireOpcodeCount(requireMethod(packet, "write",
                        "(Lnet/minecraft/network/FriendlyByteBuf;)V"),
                Opcodes.RETURN, 2);

        ClassNode graphPacket = classNode(
                "com.simibubi.create.content.trains.graph.TrackGraphPacket");
        requireField(graphPacket, "graphId", "Ljava/util/UUID;");
        requireField(graphPacket, "netId", "I");
        requireField(graphPacket, "packetDeletesGraph", "Z");

        ClassNode sync = classNode(
                "com.simibubi.create.content.trains.graph.TrackGraphSync");
        requireField(sync, "queuedPackets", "Ljava/util/List;");
        requireField(sync, "currentGraphSyncPacket",
                "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;");
        requireField(sync, "currentPayload", "I");
        MethodNode edgeAdded = requireMethod(sync, "edgeAdded",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)V");
        requireFieldAccessCount(edgeAdded, Opcodes.GETFIELD, sync.name,
                "currentGraphSyncPacket",
                "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;", 1);
        AbstractInsnNode nativeEdgeList = requireSoleFieldAccess(
                edgeAdded, Opcodes.GETFIELD, packet.name,
                "addedEdges", "Ljava/util/List;");
        requireInvocationCount(edgeAdded, Opcodes.INVOKESTATIC,
                "net/createmod/catnip/data/Couple", "create",
                "(Ljava/lang/Object;Ljava/lang/Object;)"
                        + "Lnet/createmod/catnip/data/Couple;", 1);
        requireInvocationCount(edgeAdded, Opcodes.INVOKESTATIC,
                "net/createmod/catnip/data/Pair", "of",
                "(Ljava/lang/Object;Ljava/lang/Object;)"
                        + "Lnet/createmod/catnip/data/Pair;", 2);
        requireInvocationCount(edgeAdded, Opcodes.INVOKEINTERFACE,
                "java/util/List", "add", "(Ljava/lang/Object;)Z", 1);
        MethodNode nodeRemoved = requireMethod(sync, "nodeRemoved",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackNode;)V");
        AbstractInsnNode nativePrunedEdgeList = requireSoleFieldAccess(
                nodeRemoved, Opcodes.GETFIELD, packet.name,
                "addedEdges", "Ljava/util/List;");
        AbstractInsnNode nativePrune = requireSoleInvocation(
                nodeRemoved, Opcodes.INVOKEINTERFACE, "java/util/List", "removeIf",
                "(Ljava/util/function/Predicate;)Z");
        requireInvocationCount(nodeRemoved, Opcodes.INVOKEINTERFACE,
                "java/util/List", "set", "(ILjava/lang/Object;)Ljava/lang/Object;", 0);
        AbstractInsnNode nativeEdgeInsert = requireSoleInvocation(
                edgeAdded, Opcodes.INVOKEINTERFACE, "java/util/List", "add",
                "(Ljava/lang/Object;)Z");
        requireOrderedShape(sync.name,
                "whole-entry edge insertion preserves the encoded entry identity",
                nativeEdgeList, nativeEdgeInsert);
        requireOrderedShape(sync.name,
                "whole-entry removeIf pruning occurs without entry mutation or reuse",
                nativePrunedEdgeList, nativePrune);
        MethodNode queueFlush = requireMethod(sync, "flushGraphPacket",
                "(Ljava/util/UUID;I)V");
        requireFieldAccessCount(queueFlush, Opcodes.GETFIELD, sync.name,
                "currentGraphSyncPacket",
                "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;", 3);
        requireFieldAccessCount(queueFlush, Opcodes.PUTFIELD, sync.name,
                "currentGraphSyncPacket",
                "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;", 2);
        requireFieldAccessCount(queueFlush, Opcodes.GETFIELD, sync.name,
                "currentPayload", "I", 1);
        requireFieldAccessCount(queueFlush, Opcodes.PUTFIELD, sync.name,
                "currentPayload", "I", 2);
        requireFieldAccessCount(queueFlush, Opcodes.GETFIELD, sync.name,
                "queuedPackets", "Ljava/util/List;", 1);
        AbstractInsnNode sameOwner = requireSoleInvocation(
                queueFlush, Opcodes.INVOKEVIRTUAL, "java/util/UUID", "equals",
                "(Ljava/lang/Object;)Z");
        AbstractInsnNode thresholdBranch = requireSoleOpcode(
                queueFlush, Opcodes.IF_ICMPGE);
        AbstractInsnNode earlyReturn = nextExecutable(thresholdBranch);
        AbstractInsnNode queueInsertion = requireSoleInvocation(
                queueFlush, Opcodes.INVOKEINTERFACE, "java/util/List", "add",
                "(Ljava/lang/Object;)Z");
        AbstractInsnNode discardResult = nextExecutable(queueInsertion);
        AbstractInsnNode ownerLoad = nextExecutable(discardResult);
        AbstractInsnNode nullValue = nextExecutable(ownerLoad);
        AbstractInsnNode clearCurrent = nextExecutable(nullValue);
        if (earlyReturn == null || earlyReturn.getOpcode() != Opcodes.RETURN
                || discardResult == null || discardResult.getOpcode() != Opcodes.POP
                || ownerLoad == null || ownerLoad.getOpcode() != Opcodes.ALOAD
                || nullValue == null || nullValue.getOpcode() != Opcodes.ACONST_NULL
                || !(clearCurrent instanceof FieldInsnNode clear)
                || clear.getOpcode() != Opcodes.PUTFIELD
                || !clear.owner.equals(sync.name)
                || !clear.name.equals("currentGraphSyncPacket")
                || !clear.desc.equals(
                        "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;")) {
            throw abiDrift(sync.name, "instruction shape",
                    "same-owner/payload early return and queue-before-clear", 0);
        }
        AbstractInsnNode replacementPacket = requireSoleInvocation(
                queueFlush, Opcodes.INVOKESPECIAL, packet.name, "<init>",
                "(Ljava/util/UUID;I)V");
        requireOrderedShape(sync.name,
                "same-owner-threshold-return-before-queue-clear-replacement",
                sameOwner, thresholdBranch, earlyReturn, queueInsertion,
                clearCurrent, replacementPacket);
        MethodNode serverTick = requireMethod(sync, "serverTick", "()V");
        requireFieldAccessCount(serverTick, Opcodes.GETFIELD, graphPacket.name,
                "packetDeletesGraph", "Z", 1);
        AbstractInsnNode managerGate = requireSoleInvocation(
                serverTick, Opcodes.INVOKEINTERFACE, "java/util/Map", "containsKey",
                "(Ljava/lang/Object;)Z");
        AbstractInsnNode incrementalSend = requireSoleInvocation(
                serverTick, Opcodes.INVOKEINTERFACE,
                "net/createmod/catnip/platform/services/NetworkHelper",
                "sendToAllClients",
                "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V");
        requireOrderedShape(sync.name, "manager-gate-before-incremental-send",
                managerGate, incrementalSend);
        MethodNode flushFull = requireMethod(sync, "flushAndCreateNew",
                "(Lcom/simibubi/create/content/trains/graph/TrackGraph;"
                        + "Lnet/minecraft/server/level/ServerPlayer;"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;)"
                        + "Lcom/simibubi/create/content/trains/graph/TrackGraphSyncPacket;");
        AbstractInsnNode fullSend = requireSoleInvocation(
                flushFull, Opcodes.INVOKEINTERFACE,
                "net/createmod/catnip/platform/services/NetworkHelper", "sendToClient",
                "(Lnet/minecraft/server/level/ServerPlayer;"
                        + "Lnet/minecraft/network/protocol/common/custom/"
                        + "CustomPacketPayload;)V");
        AbstractInsnNode nextPacket = requireSoleInvocation(
                flushFull, Opcodes.INVOKESPECIAL, packet.name, "<init>",
                "(Ljava/util/UUID;I)V");
        requireOrderedShape(sync.name, "full-send-before-next-packet", fullSend, nextPacket);

        ClassNode pair = classNode("net.createmod.catnip.data.Pair");
        requireField(pair, "first", "Ljava/lang/Object;");
        requireField(pair, "second", "Ljava/lang/Object;");
        requireMethod(pair, "getFirst", "()Ljava/lang/Object;");
        requireMethod(pair, "getSecond", "()Ljava/lang/Object;");
    }

    private static void preflightTrackGraphClientAbi() {
        ClassNode packet = classNode("com.simibubi.create.content.trains.graph.TrackGraphPacket");
        requireField(packet, "graphId", "Ljava/util/UUID;");
        requireField(packet, "packetDeletesGraph", "Z");
        requireMethod(packet, "handle", "(Lnet/minecraft/client/player/LocalPlayer;)V");
        requireInvocation(packet, "handle", "(Lnet/minecraft/client/player/LocalPlayer;)V",
                Opcodes.INVOKEVIRTUAL,
                "com/simibubi/create/content/trains/GlobalRailwayManager", "getOrCreateGraph",
                "(Ljava/util/UUID;I)Lcom/simibubi/create/content/trains/graph/TrackGraph;");
        ClassNode state = classNode("dev.ringworld.client.ClientRingState");
        requireMethod(state, "set", "(Ldev/ringworld/world/RingGeometry;IIIJ)V");
        requireMethod(state, "clear", "()V");
    }

    private static void requireInvocationCount(
            MethodNode method, int opcode, String owner, String name, String descriptor,
            long expected) {
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode invocation
                    && invocation.getOpcode() == opcode
                    && invocation.owner.equals(owner)
                    && invocation.name.equals(name)
                    && invocation.desc.equals(descriptor)) count++;
        }
        if (count != expected) {
            throw new IllegalStateException(
                    "Qualified Create/Flywheel compatibility ABI drift: " + method.name
                            + " invocation " + owner + "." + name + descriptor
                            + " expected " + expected + ", found " + count);
        }
    }

    private static void requireFieldAccessCount(
            MethodNode method, int opcode, String owner, String name, String descriptor,
            long expected) {
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction instanceof FieldInsnNode field
                    && field.getOpcode() == opcode
                    && field.owner.equals(owner)
                    && field.name.equals(name)
                    && field.desc.equals(descriptor)) count++;
        }
        if (count != expected) {
            throw new IllegalStateException(
                    "Qualified Create/Flywheel compatibility ABI drift: " + method.name
                            + " field " + owner + "." + name + descriptor
                            + " expected " + expected + ", found " + count);
        }
    }

    private static void requireOpcodeCount(MethodNode method, int opcode, long expected) {
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction.getOpcode() == opcode) count++;
        }
        if (count != expected) {
            throw new IllegalStateException(
                    "Qualified Create/Flywheel compatibility ABI drift: " + method.name
                            + method.desc + " opcode " + opcode + " expected " + expected
                            + ", found " + count);
        }
    }

    private static ClassNode classNode(String target) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(target);
            if (node == null) throw new ClassNotFoundException(target);
            return node;
        } catch (ClassNotFoundException | IOException exception) {
            throw new IllegalStateException(
                    "Qualified Create compatibility target is missing: " + target, exception);
        }
    }

    private static void requireField(ClassNode owner, String name, String descriptor) {
        long count = owner.fields.stream()
                .filter(field -> field.name.equals(name) && field.desc.equals(descriptor))
                .count();
        if (count != 1) {
            throw abiDrift(owner.name, "field", name + descriptor, count);
        }
    }

    private static MethodNode requireMethod(
            ClassNode owner, String name, String descriptor) {
        List<MethodNode> matches = owner.methods.stream()
                .filter(method -> method.name.equals(name) && method.desc.equals(descriptor))
                .toList();
        if (matches.size() != 1) {
            throw abiDrift(owner.name, "method", name + descriptor, matches.size());
        }
        return matches.getFirst();
    }

    private static void requireInvocation(
            ClassNode owner, String methodName, String methodDescriptor,
            int opcode, String targetOwner, String targetName, String targetDescriptor) {
        MethodNode method = requireMethod(owner, methodName, methodDescriptor);
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode invocation
                    && invocation.getOpcode() == opcode
                    && invocation.owner.equals(targetOwner)
                    && invocation.name.equals(targetName)
                    && invocation.desc.equals(targetDescriptor)) {
                count++;
            }
        }
        if (count != 1) {
            throw abiDrift(owner.name, "invocation",
                    targetOwner + "." + targetName + targetDescriptor, count);
        }
    }

    private static AbstractInsnNode requireSoleInvocation(
            MethodNode method, int opcode, String owner, String name, String descriptor) {
        AbstractInsnNode match = null;
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction instanceof MethodInsnNode invocation
                    && invocation.getOpcode() == opcode
                    && invocation.owner.equals(owner)
                    && invocation.name.equals(name)
                    && invocation.desc.equals(descriptor)) {
                match = instruction;
                count++;
            }
        }
        if (count != 1) {
            throw abiDrift(owner, "invocation", name + descriptor, count);
        }
        return match;
    }

    private static AbstractInsnNode requireSoleFieldAccess(
            MethodNode method, int opcode, String owner, String name, String descriptor) {
        AbstractInsnNode match = null;
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction instanceof FieldInsnNode field
                    && field.getOpcode() == opcode
                    && field.owner.equals(owner)
                    && field.name.equals(name)
                    && field.desc.equals(descriptor)) {
                match = instruction;
                count++;
            }
        }
        if (count != 1) {
            throw abiDrift(owner, "field access", name + descriptor, count);
        }
        return match;
    }

    private static AbstractInsnNode requireSoleOpcode(MethodNode method, int opcode) {
        AbstractInsnNode match = null;
        long count = 0;
        for (var instruction = method.instructions.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction.getOpcode() == opcode) {
                match = instruction;
                count++;
            }
        }
        if (count != 1) {
            throw abiDrift(method.name, "opcode", Integer.toString(opcode), count);
        }
        return match;
    }

    private static AbstractInsnNode nextExecutable(AbstractInsnNode instruction) {
        if (instruction == null) return null;
        AbstractInsnNode next = instruction.getNext();
        while (next != null && next.getOpcode() < 0) next = next.getNext();
        return next;
    }

    private static void requireOrderedShape(
            String owner, String name, AbstractInsnNode... instructions) {
        for (int index = 1; index < instructions.length; index++) {
            if (instructions[index - 1] == null || instructions[index] == null
                    || !appearsBefore(instructions[index - 1], instructions[index])) {
                throw abiDrift(owner, "instruction shape", name, 0);
            }
        }
    }

    private static boolean appearsBefore(AbstractInsnNode first, AbstractInsnNode second) {
        for (AbstractInsnNode cursor = first.getNext(); cursor != null; cursor = cursor.getNext()) {
            if (cursor == second) return true;
        }
        return false;
    }

    private static IllegalStateException abiDrift(
            String owner, String kind, String member, long count) {
        return new IllegalStateException(
                "Qualified Create/Flywheel compatibility ABI drift: " + owner + " "
                        + kind + " " + member + " expected exactly once, found " + count);
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (isTrackRenderDiagnostic(mixinClassName)) {
            return enabled && FMLLoader.getDist() == Dist.CLIENT
                    && Boolean.getBoolean("ringworld.createCompatTrainRenderAudit");
        }
        String name = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        return FLYWHEEL_MIXINS.contains(name) ? flywheelEnabled : enabled;
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass,
                          String mixinClassName, IMixinInfo mixinInfo) {
        if (!shouldApplyMixin(targetClassName, mixinClassName)) return;
        if (isTrackRenderDiagnostic(mixinClassName)) {
            RingWorldMod.LOGGER.info("[create-track-render-audit] applied target={} mixin={}",
                    targetClassName, mixinClassName);
            return;
        }
        String simpleName = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        if (CLIENT_MIXINS.contains(simpleName)) {
            APPLIED_CLIENT_MIXINS.add(mixinClassName);
        } else {
            APPLIED_SERVER_MIXINS.add(mixinClassName);
        }
        String category = MACHINE_MIXINS.contains(simpleName) ? "create-compat-mixin" : "create-rail-mixin";
        RingWorldMod.LOGGER.info("[{}] applied target={} mixin={}", category, targetClassName, mixinClassName);
    }

    private static boolean isTrackRenderDiagnostic(String mixinClassName) {
        return mixinClassName.endsWith(".diagnostic.TrackRendererDiagnosticMixin");
    }

    public static int machineServerMixinCount() {
        return machineCount(APPLIED_SERVER_MIXINS);
    }

    public static int machineClientMixinCount() {
        return machineCount(APPLIED_CLIENT_MIXINS);
    }

    private static int machineCount(Set<String> applied) {
        return (int) applied.stream().map(name -> name.substring(name.lastIndexOf('.') + 1))
                .filter(MACHINE_MIXINS::contains).count();
    }

    public static boolean exactTupleEnabled() {
        return exactTupleEnabled;
    }

    /** Keep client fixture expectations in sync with the registered renderer set. */
    public static int expectedClientMixinCount() {
        return CLIENT_MIXINS.size();
    }

    public static int expectedMachineClientMixinCount() {
        return (int) CLIENT_MIXINS.stream().filter(MACHINE_MIXINS::contains).count();
    }

    /** The multiblock adapter handles both tanks and vaults, with one additional tank adapter. */
    public static int expectedServerMixinCount() {
        return SERVER_TARGETS.size();
    }

    public static List<String> commonTargetNames() {
        return SERVER_TARGETS;
    }

    public static int appliedServerMixinCount() {
        return APPLIED_SERVER_MIXINS.size();
    }

    public static int appliedClientMixinCount() {
        return APPLIED_CLIENT_MIXINS.size();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass,
                         String mixinClassName, IMixinInfo mixinInfo) { }
}
