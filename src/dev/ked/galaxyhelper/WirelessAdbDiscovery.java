package dev.ked.galaxyhelper;

import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.IntConsumer;

final class WirelessAdbDiscovery implements NsdManager.DiscoveryListener {
    private static final String SERVICE_TYPE = "_adb-tls-connect._tcp";

    private final NsdManager manager;
    private final Executor main;
    private final IntConsumer portChanged;
    private final Runnable discoveryFailed;
    private final Map<Service, Resolution> services = new HashMap<>();
    private boolean running;
    private int port;

    WirelessAdbDiscovery(NsdManager manager, Executor main, IntConsumer portChanged,
                         Runnable discoveryFailed) {
        this.manager = manager;
        this.main = main;
        this.portChanged = portChanged;
        this.discoveryFailed = discoveryFailed;
    }

    void start() {
        running = true;
        manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, (Network) null, main, this);
    }

    void stop() {
        if (running) {
            running = false;
            manager.stopServiceDiscovery(this);
        }
        for (Resolution resolution : services.values()) {
            manager.unregisterServiceInfoCallback(resolution);
        }
        services.clear();
    }

    @Override public void onDiscoveryStarted(String type) {}
    @Override public void onDiscoveryStopped(String type) {}
    @Override public void onStopDiscoveryFailed(String type, int error) {}

    @Override public void onStartDiscoveryFailed(String type, int error) {
        if (running) {
            running = false;
            discoveryFailed.run();
        }
    }

    @Override public void onServiceFound(NsdServiceInfo info) {
        Service service = new Service(info.getServiceName(), info.getNetwork());
        if (!running || services.containsKey(service)) return;
        Resolution resolution = new Resolution(service);
        services.put(service, resolution);
        manager.registerServiceInfoCallback(info, main, resolution);
    }

    @Override public void onServiceLost(NsdServiceInfo info) {
        Resolution resolution = services.remove(new Service(info.getServiceName(), info.getNetwork()));
        if (resolution != null) {
            manager.unregisterServiceInfoCallback(resolution);
            updatePort();
        }
    }

    private void updatePort() {
        if (!running) return;
        int candidate = 0;
        for (Resolution resolution : services.values()) {
            if (resolution.port == 0) continue;
            if (candidate != 0 && resolution.port != candidate) {
                candidate = 0;
                break;
            }
            candidate = resolution.port;
        }
        if (candidate != port) {
            port = candidate;
            portChanged.accept(port);
        }
    }

    private static boolean isLocal(InetAddress address) {
        try {
            return !address.isLoopbackAddress() && NetworkInterface.getByInetAddress(address) != null;
        } catch (SocketException exception) {
            return false;
        }
    }

    private record Service(String name, Network network) {}

    private final class Resolution implements NsdManager.ServiceInfoCallback {
        private final Service service;
        private int port;

        private Resolution(Service service) {
            this.service = service;
        }

        @Override public void onServiceInfoCallbackRegistrationFailed(int error) {
            services.remove(service, this);
            updatePort();
        }

        @Override public void onServiceUpdated(NsdServiceInfo info) {
            boolean local = info.getHostAddresses().stream().anyMatch(WirelessAdbDiscovery::isLocal);
            int advertisedPort = info.getPort();
            port = local && advertisedPort > 0 && advertisedPort <= 65535 ? advertisedPort : 0;
            updatePort();
        }

        @Override public void onServiceLost() {
            port = 0;
            updatePort();
        }

        @Override public void onServiceInfoCallbackUnregistered() {}
    }
}
