package dev.ringworld.server;

import java.util.ArrayList;
import net.minecraftforge.network.NetworkEvent;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Initializes the two legacy Forge listener lists before registry-backed fixtures. */
public final class ForgeDecoderTestBootstrap implements BeforeAllCallback {
    @Override
    public void beforeAll(ExtensionContext context) {
        if (context.getRequiredTestClass() != RingAtlasSectionDecoderTest.class
                && !context.getRequiredTestClass().getName().equals("dev.ringworld.world.RingWallShaderStyleTest")
                && !context.getRequiredTestClass().getName().equals("dev.ringworld.world.RingTorusTest")) return;

        // ModLauncher normally supplies the no-argument constructors that EventBus uses on first lookup.
        // On a plain JVM the public event instances initialize those same lists before Bootstrap starts FML networking.
        new NetworkEvent(() -> {
            throw new IllegalStateException("The test fixture has no network connection");
        }).getListenerList();
        new NetworkEvent.GatherLoginPayloadsEvent(new ArrayList<>(), true).getListenerList();
    }
}
