package pl.firestar.tworca;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class FirestarTworca extends JavaPlugin implements Listener, TabExecutor {

    private final Set<UUID> creators = new HashSet<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private File dataFile;
    private BukkitTask task;
    private Particle particle = Particle.FLAME;
    private int tick = 0;

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadData();
        loadParticle();

        if (getCommand("trybtworcy") != null) {
            getCommand("trybtworcy").setExecutor(this);
            getCommand("trybtworcy").setTabCompleter(this);
        }
        getServer().getPluginManager().registerEvents(this, this);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (creators.contains(p.getUniqueId())) applyVisuals(p);
        }

        task = Bukkit.getScheduler().runTaskTimer(this, this::tickVisuals, 0L, 2L);
        getLogger().info("FirestarTworca wlaczony.");
    }

    @Override
    public void onDisable() {
        if (task != null) task.cancel();
        saveData();
        for (BossBar bar : bars.values()) bar.removeAll();
        bars.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (creators.contains(p.getUniqueId())) p.setPlayerListName(null);
        }
    }

    // ------------------------------------------------------------------ data

    private void loadData() {
        dataFile = new File(getDataFolder(), "data.yml");
        creators.clear();
        if (!dataFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        for (String s : yml.getStringList("creators")) {
            try {
                creators.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveData() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("creators", creators.stream().map(UUID::toString).collect(Collectors.toList()));
        try {
            getDataFolder().mkdirs();
            yml.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Nie udalo sie zapisac data.yml: " + e.getMessage());
        }
    }

    private void loadParticle() {
        try {
            particle = Particle.valueOf(getConfig().getString("visual.particle-type", "FLAME").toUpperCase());
        } catch (IllegalArgumentException e) {
            particle = Particle.FLAME;
        }
    }

    // ------------------------------------------------------------------ helpers

    private String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    private int percent() {
        return Math.max(0, Math.min(100, getConfig().getInt("lose-percent", 50)));
    }

    private String raw(String key, String... rep) {
        String s = getConfig().getString("messages." + key, "&cBrak wiadomosci: " + key);
        for (int i = 0; i + 1 < rep.length; i += 2) s = s.replace(rep[i], rep[i + 1]);
        return color(s);
    }

    private String msg(String key, String... rep) {
        return color(getConfig().getString("prefix", "")) + raw(key, rep);
    }

    private void sound(Player p, String path, float pitch) {
        String name = getConfig().getString("sounds." + path, "");
        if (name.isEmpty()) return;
        try {
            p.playSound(p.getLocation(), Sound.valueOf(name.toUpperCase()), 1f, pitch);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private boolean isCreator(Player p) {
        return creators.contains(p.getUniqueId());
    }

    // ------------------------------------------------------------------ toggle + visuals

    private void setCreator(Player p, boolean on) {
        if (on) {
            creators.add(p.getUniqueId());
            applyVisuals(p);
            p.sendMessage(msg("enabled"));
            p.sendMessage(msg("enabled-info-1"));
            p.sendMessage(msg("enabled-info-2", "{percent}", String.valueOf(percent())));
            p.sendTitle(raw("title-on"), raw("subtitle-on"), 5, 40, 10);
            sound(p, "enable", 1.2f);
        } else {
            creators.remove(p.getUniqueId());
            removeVisuals(p);
            p.sendMessage(msg("disabled"));
            p.sendTitle(raw("title-off"), raw("subtitle-off"), 5, 40, 10);
            sound(p, "disable", 0.8f);
        }
        saveData();
    }

    private void applyVisuals(Player p) {
        if (getConfig().getBoolean("visual.bossbar", true)) {
            BossBar bar = bars.get(p.getUniqueId());
            if (bar == null) {
                BarColor c;
                try {
                    c = BarColor.valueOf(getConfig().getString("visual.bossbar-color", "YELLOW").toUpperCase());
                } catch (IllegalArgumentException e) {
                    c = BarColor.YELLOW;
                }
                bar = Bukkit.createBossBar(color(getConfig().getString("visual.bossbar-title", "")), c, BarStyle.SOLID);
                bar.setProgress(1.0);
                bars.put(p.getUniqueId(), bar);
            }
            bar.addPlayer(p);
        }
        String prefix = getConfig().getString("visual.tablist-prefix", "");
        if (!prefix.isEmpty()) p.setPlayerListName(color(prefix) + p.getName());
    }

    private void removeVisuals(Player p) {
        BossBar bar = bars.remove(p.getUniqueId());
        if (bar != null) bar.removeAll();
        p.setPlayerListName(null);
    }

    private void tickVisuals() {
        tick++;
        boolean particles = getConfig().getBoolean("visual.particles", true);
        boolean actionbar = getConfig().getBoolean("visual.actionbar", true);

        for (UUID id : creators) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) continue;

            if (particles) {
                double rot = tick * 0.35;
                double height = (tick % 12) / 12.0 * 1.9;
                for (int i = 0; i < 2; i++) {
                    double a = rot + i * Math.PI;
                    Location l = p.getLocation().add(Math.cos(a) * 0.8, 0.1 + height, Math.sin(a) * 0.8);
                    p.getWorld().spawnParticle(particle, l, 1, 0, 0, 0, 0);
                }
            }
            if (actionbar && tick % 10 == 0) {
                String text = color(getConfig().getString("visual.actionbar-text", ""))
                        .replace("{percent}", String.valueOf(percent()));
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
            }
        }
    }

    // ------------------------------------------------------------------ command

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("firestartworca.admin")) {
                sender.sendMessage(msg("no-permission"));
                return true;
            }
            reloadConfig();
            loadParticle();
            for (BossBar bar : bars.values()) bar.removeAll();
            bars.clear();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (isCreator(p)) applyVisuals(p);
            }
            sender.sendMessage(msg("reloaded"));
            return true;
        }

        if (!(sender instanceof Player)) {
            sender.sendMessage(msg("only-players"));
            return true;
        }
        Player p = (Player) sender;
        if (!p.hasPermission("firestartworca.use")) {
            p.sendMessage(msg("no-permission"));
            return true;
        }

        boolean current = isCreator(p);
        if (args.length > 0 && args[0].equalsIgnoreCase("on")) {
            if (current) {
                p.sendMessage(msg("already-on"));
                return true;
            }
            setCreator(p, true);
        } else if (args.length > 0 && args[0].equalsIgnoreCase("off")) {
            if (!current) {
                p.sendMessage(msg("already-off"));
                return true;
            }
            setCreator(p, false);
        } else {
            setCreator(p, !current);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length != 1) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String s : new String[]{"on", "off", "reload"}) {
            if (s.startsWith(args[0].toLowerCase())) out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ events

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (isCreator(e.getPlayer())) applyVisuals(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        BossBar bar = bars.remove(e.getPlayer().getUniqueId());
        if (bar != null) bar.removeAll();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        // 1) Zabojca jest tworca -> ofiara nie traci nic
        if (isCreator(killer)) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            if (getConfig().getBoolean("keep-exp-when-killed-by-creator", true)) {
                e.setKeepLevel(true);
                e.setDroppedExp(0);
            }
            killer.sendMessage(msg("killer-notify", "{victim}", victim.getName()));
            victim.sendMessage(msg("victim-notify", "{killer}", killer.getName()));
            sound(killer, "creator-kill", 1.3f);
            return;
        }

        // 2) Ofiara jest tworca -> traci X% ekwipunku losowo
        if (isCreator(victim)) {
            PlayerInventory inv = victim.getInventory();
            ItemStack[] contents = inv.getContents();
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < contents.length; i++) {
                ItemStack it = contents[i];
                if (it != null && !it.getType().isAir()) slots.add(i);
            }

            e.setKeepInventory(true);
            e.getDrops().clear();

            int toLose = (int) Math.ceil(slots.size() * percent() / 100.0);
            if (toLose <= 0 || slots.isEmpty()) {
                victim.sendMessage(msg("creator-lost-nothing", "{killer}", killer.getName()));
                return;
            }

            Collections.shuffle(slots);
            Location loc = victim.getLocation();
            for (int i = 0; i < toLose; i++) {
                int slot = slots.get(i);
                ItemStack item = contents[slot];
                inv.setItem(slot, null);
                loc.getWorld().dropItemNaturally(loc, item);
            }

            victim.sendMessage(msg("creator-lost",
                    "{killer}", killer.getName(),
                    "{count}", String.valueOf(toLose),
                    "{percent}", String.valueOf(percent())));
            sound(victim, "creator-death", 0.9f);
        }
    }
}
