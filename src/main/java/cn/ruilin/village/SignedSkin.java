package cn.ruilin.village;

import static cn.ruilin.village.Nbt.require;

import com.destroystokyo.paper.profile.ProfileProperty;

import io.papermc.paper.datacomponent.item.ResolvableProfile;

import org.bukkit.entity.Mannequin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;

/** Static, signed texture data. No network calls. Only the client fetches the Mojang texture. */
final record SignedSkin(String value, String signature, UUID profileId, String name, String hash) {
    static SignedSkin read(Path home, String key) throws Exception {
        require(key.matches("[a-z0-9_-]{1,64}"), "皮肤名称无效");
        Path folder = home.resolve("skins");
        Files.createDirectories(folder);
        require(!Files.isSymbolicLink(folder), "skins 请使用实际目录");
        Path path = folder.resolve(key + ".yml");
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS), "Missing skin profile");
        return parse(new String(Composer.bytes(path, 32768), StandardCharsets.UTF_8));
    }

    static SignedSkin parse(String text) throws Exception {
        var fields = VillageBootstrap.parse(text);
        String v = Objects.toString(fields.get("value"), "").trim();
        String sig = Objects.toString(fields.get("signature"), "").trim();
        require(!v.isEmpty() && !sig.isEmpty(), "需同时提供 value 和 signature");
        var decoder = Base64.getDecoder();
        byte[] signature = decoder.decode(sig);
        boolean checked = false;
        // Mojang profilePropertyKeys snapshot from https://api.minecraftservices.com/publickeys .
        try (var in = SignedSkin.class.getResourceAsStream("/profile-property-keys.txt")) {
            var keys =
                    new String(
                            Objects.requireNonNull(in).readAllBytes(), StandardCharsets.US_ASCII);
            for (String line : keys.lines().toList()) {
                if (line.isBlank()) continue;
                var pub =
                        KeyFactory.getInstance("RSA")
                                .generatePublic(
                                        new X509EncodedKeySpec(decoder.decode(line.trim())));
                var verifier = Signature.getInstance("SHA1withRSA");
                verifier.initVerify(pub);
                verifier.update(v.getBytes(StandardCharsets.US_ASCII));
                if (verifier.verify(signature)) {
                    checked = true;
                    break;
                }
            }
        }
        require(checked, "纹理签名校验失败");
        var data = VillageBootstrap.parse(new String(decoder.decode(v), StandardCharsets.UTF_8));
        String id = Objects.toString(data.get("profileId"), "").replace("-", "");
        String name = Objects.toString(data.get("profileName"), "");
        require(id.matches("[a-fA-F0-9]{32}") && name.matches("[A-Za-z0-9_]{1,16}"), "纹理档案不完整");
        UUID uuid =
                UUID.fromString(
                        id.substring(0, 8)
                                + "-"
                                + id.substring(8, 12)
                                + "-"
                                + id.substring(12, 16)
                                + "-"
                                + id.substring(16, 20)
                                + "-"
                                + id.substring(20));
        var skin = (Map<?, ?>) ((Map<?, ?>) data.get("textures")).get("SKIN");
        String url = Objects.toString(skin.get("url"), "");
        require(
                url.matches("https?://textures[.]minecraft[.]net/texture/[a-f0-9]{32,64}"),
                "纹理来源不正确");
        return new SignedSkin(v, sig, uuid, name, url.substring(url.lastIndexOf('/') + 1));
    }

    ProfileProperty property() {
        return new ProfileProperty("textures", value, signature);
    }

    ResolvableProfile profile() {
        return ResolvableProfile.resolvableProfile()
                .uuid(profileId)
                .name(name)
                .addProperty(property())
                .build();
    }

    static void layers(Mannequin actor) {
        var parts = actor.getSkinParts();
        parts.setHatsEnabled(true);
        parts.setJacketEnabled(true);
        parts.setLeftSleeveEnabled(true);
        parts.setRightSleeveEnabled(true);
        parts.setLeftPantsEnabled(true);
        parts.setRightPantsEnabled(true);
        actor.setSkinParts(parts);
    }
}
