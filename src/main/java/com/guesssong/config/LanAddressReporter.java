package com.guesssong.config;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.MusicScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * 启动完成后在控制台打印局域网访问地址，方便手机直接输入。
 */
@Component
public class LanAddressReporter implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(LanAddressReporter.class);

    private static final String[] VIRTUAL_NAME_HINTS = {
            "vmware", "virtualbox", "vethernet", "hyper-v", "docker", "br-", "veth",
            "tap", "tun", "wsl", "loopback", "bluetooth", "npcap", "zerotier", "tailscale"
    };

    private final AppProperties properties;
    private final MusicScanner scanner;

    @Value("${server.port:8080}")
    private int port;

    @Value("${server.address:0.0.0.0}")
    private String bindAddress;

    public LanAddressReporter(AppProperties properties, MusicScanner scanner) {
        this.properties = properties;
        this.scanner = scanner;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        MusicLibrary library = scanner.scan();
        List<String> urls = lanUrls();

        log.info("");
        log.info("============================================================");
        log.info("  听歌猜歌名 已启动，监听 {}:{}", bindAddress, port);
        log.info("------------------------------------------------------------");
        if (urls.isEmpty()) {
            log.info("  没找到局域网 IPv4 地址，请确认电脑已联网。");
        } else {
            log.info("  手机浏览器输入下面地址（与电脑在同一个局域网：同一 Wi-Fi、同一路由器或热点）:");
            for (String url : urls) {
                log.info("    {}", url);
            }
        }
        log.info("  本机访问: http://{}:{}", InetAddress.getLoopbackAddress().getHostAddress(), port);
        log.info("------------------------------------------------------------");
        log.info("  题库目录: {}", scanner.musicRoot());
        log.info("  已扫描到: {} 个板块 / {} 首歌", library.boards().size(), library.totalSongs());
        log.info("  数据目录: {}", scanner.dataRoot());
        if (library.totalSongs() == 0) {
            log.info("  题库是空的：把音频放进 {}/板块名/ 后刷新页面即可", scanner.musicRoot());
        }
        log.info("  手机打不开？检查是否在同一局域网，并放行 TCP {} 端口", port);
        log.info("============================================================");
        log.info("");
    }

    private List<String> lanUrls() {
        Set<String> urls = new LinkedHashSet<>();
        try {
            for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!isUsable(networkInterface)) {
                    continue;
                }
                for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress() || address.isLinkLocalAddress()) {
                        continue;
                    }
                    urls.add("http://" + address.getHostAddress() + ":" + port);
                }
            }
        } catch (Exception e) {
            log.debug("枚举网卡失败", e);
        }
        return new ArrayList<>(urls);
    }

    private boolean isUsable(NetworkInterface networkInterface) throws Exception {
        if (!networkInterface.isUp() || networkInterface.isLoopback() || networkInterface.isVirtual()) {
            return false;
        }
        String name = networkInterface.getName().toLowerCase(Locale.ROOT);
        String display = networkInterface.getDisplayName() == null
                ? "" : networkInterface.getDisplayName().toLowerCase(Locale.ROOT);
        for (String hint : VIRTUAL_NAME_HINTS) {
            if (name.contains(hint) || display.contains(hint)) {
                return false;
            }
        }
        return true;
    }
}
