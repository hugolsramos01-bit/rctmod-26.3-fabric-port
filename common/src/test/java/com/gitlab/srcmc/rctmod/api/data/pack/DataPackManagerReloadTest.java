package com.gitlab.srcmc.rctmod.api.data.pack;

import java.lang.reflect.Proxy;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

class DataPackManagerReloadTest {
    @Test
    void canKeepResourcesOpenForTheFollowupTrainerLoad() {
        var manager = new TrackingDataPackManager();

        manager.reloadKeepingResourcesOpen(emptyResourceManager());

        Assertions.assertFalse(manager.closed);
    }

    @Test
    void regularReloadStillClosesResourcesAfterLoading() {
        var manager = new TrackingDataPackManager();

        manager.reloadAndClose(emptyResourceManager());

        Assertions.assertTrue(manager.closed);
    }

    private static ResourceManager emptyResourceManager() {
        return (ResourceManager)Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
            new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                if(method.getName().equals("listPacks")) {
                    return Stream.empty();
                }
                throw new UnsupportedOperationException(method.getName());
            });
    }

    private static final class TrackingDataPackManager extends DataPackManager {
        private boolean closed;

        private TrackingDataPackManager() {
            super(PackType.CLIENT_RESOURCES);
        }

        private void reloadKeepingResourcesOpen(ResourceManager resourceManager) {
            this.reload(resourceManager, false);
        }

        private void reloadAndClose(ResourceManager resourceManager) {
            this.reload(resourceManager);
        }

        @Override
        public void close() {
            this.closed = true;
            super.close();
        }
    }
}
