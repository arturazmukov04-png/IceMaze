package ru.smp.icemaze;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.boss.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public class IceMazePlugin extends JavaPlugin {
    Maze maze;
    boolean open, ending;
    private BossBar bar;
    private int total, left;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Maze.restore(this); // если сервер упал во время ивента
        getServer().getPluginManager().registerEvents(new MazeListener(this), this);
        getServer().getScheduler().runTaskTimer(this, this::second, 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (maze != null && !ending) finish("Ивент остановлен: сервер выключается.");
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 1 && a[0].equalsIgnoreCase("setreward")) {
            if (!(s instanceof Player p) || p.getInventory().getItemInMainHand().getType().isAir()) {
                msg(s, "Возьми ледяной арбалет в руку.");
                return true;
            }
            YamlConfiguration yml = new YamlConfiguration();
            yml.set("item", p.getInventory().getItemInMainHand().clone());
            try {
                yml.save(new File(getDataFolder(), "reward.yml"));
                msg(s, "Награда сохранена.");
            } catch (Exception e) {
                msg(s, "Ошибка: " + e.getMessage());
            }
            return true;
        }
        if (a.length == 1 && a[0].equalsIgnoreCase("stop")) {
            if (maze == null) msg(s, "Ивент не идёт.");
            else finish("Ивент остановлен администратором.");
            return true;
        }
        if (a.length != 4) return false;
        if (maze != null) { msg(s, "Ивент уже идёт."); return true; }
        if (reward() == null) { msg(s, "Сначала /icemaze setreward с арбалетом в руке."); return true; }
        Location base = s instanceof Player p ? p.getLocation() : new Location(Bukkit.getWorlds().get(0), 0, 64, 0);
        try {
            Location center = new Location(base.getWorld(), coord(a[0], base.getX()),
                    coord(a[1], base.getY()), coord(a[2], base.getZ()));
            String t = a[3].toLowerCase();
            int seconds = Integer.parseInt(t.replaceAll("[smсм]$", "")) * (t.endsWith("m") || t.endsWith("м") ? 60 : 1);
            if (seconds < 5 || seconds > 86400) { msg(s, "Время: от 5 секунд до 24 часов."); return true; }
            Maze m = new Maze(this, center, Math.max(9, Math.min(23, getConfig().getInt("cells", 17))));
            String problem = m.problem();
            if (problem != null) { msg(s, "Здесь строить нельзя: " + problem); return true; }
            m.build(getConfig().getInt("fake-chests", 35));
            maze = m;
            open = false;
            total = left = seconds;
            bar = Bukkit.createBossBar("§bЛедяной лабиринт", BarColor.BLUE, BarStyle.SOLID);
            Bukkit.broadcastMessage("§b❄ Ледяной лабиринт появился на " + m.cx + " " + m.cy + " " + m.cz
                    + "! Дверь откроется через " + time(seconds));
        } catch (NumberFormatException e) {
            msg(s, "Пример: /icemaze ~ ~ ~ 2m");
        } catch (Exception e) {
            getLogger().severe("Постройка не удалась: " + e);
            Maze.restore(this);
            msg(s, "Ошибка постройки, смотри консоль.");
        }
        return true;
    }

    private static double coord(String s, double base) {
        if (s.startsWith("~")) return base + (s.length() == 1 ? 0 : Double.parseDouble(s.substring(1)));
        return Double.parseDouble(s);
    }

    private static String time(int s) { return String.format("%d:%02d", s / 60, s % 60); }

    private void second() {
        if (maze == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            bar.addPlayer(p);
            // до открытия двери внутри никого быть не должно
            if (!open && maze.contains(p.getLocation()) && p.getGameMode() != GameMode.SPECTATOR
                    && !p.hasPermission("icemaze.admin")) p.teleport(maze.exit());
        }
        left--;
        bar.setTitle(open ? "§bЛедяной лабиринт §f— осталось " + time(left) : "§bДверь откроется через §f" + time(left));
        bar.setProgress(Math.max(0, Math.min(1, (double) left / total)));
        if (left > 0) return;
        if (open) { finish("Время вышло, арбалет никто не нашёл."); return; }
        open = true;
        maze.openDoor();
        total = left = Math.max(1, getConfig().getInt("duration-minutes", 30)) * 60;
        Bukkit.broadcastMessage("§b❄ Дверь лабиринта открыта! Найдите настоящий сундук.");
    }

    void win(Player p) {
        if (maze == null || ending) return;
        for (ItemStack rest : p.getInventory().addItem(reward()).values())
            p.getWorld().dropItem(maze.exit(), rest).setOwner(p.getUniqueId());
        finish("§e" + p.getName() + "§b нашёл Ледяной арбалет!");
    }

    private void finish(String text) {
        ending = true;
        for (Player p : Bukkit.getOnlinePlayers())
            if (maze.contains(p.getLocation())) {
                p.closeInventory();
                p.teleport(maze.exit());
                p.setFallDistance(0);
            }
        Maze.restore(this);
        bar.removeAll();
        maze = null;
        ending = false;
        Bukkit.broadcastMessage("§b❄ " + text);
    }

    private ItemStack reward() {
        return YamlConfiguration.loadConfiguration(new File(getDataFolder(), "reward.yml")).getItemStack("item");
    }

    static void msg(CommandSender s, String t) { s.sendMessage("§b[Лабиринт] §f" + t); }
}
