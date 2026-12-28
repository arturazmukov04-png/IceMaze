package ru.smp.icemaze;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public class Maze {
    private static final int WALL = 5; // высота стен
    private final IceMazePlugin plugin;
    final World world;
    final int cx, cy, cz, cells, size, x0, z0;
    Block realChest;

    Maze(IceMazePlugin plugin, Location c, int cells) {
        this.plugin = plugin;
        this.world = c.getWorld();
        this.cx = c.getBlockX();
        this.cy = c.getBlockY();
        this.cz = c.getBlockZ();
        this.cells = cells | 1;          // нечётное число, чтобы вход был по центру
        this.size = this.cells * 4 + 1;  // проход 3 блока + стена 1
        this.x0 = cx - size / 2;
        this.z0 = cz - size / 2;
    }

    boolean contains(Location l) {
        int x = l.getBlockX() - x0, y = l.getBlockY(), z = l.getBlockZ() - z0;
        return world.equals(l.getWorld()) && x >= 0 && x < size && z >= 0 && z < size && y >= cy - 1 && y <= cy + WALL;
    }

    Location exit() {
        int z = z0 + size + 2;
        int y = Math.max(cy, world.getHighestBlockYAt(cx, z) + 1);
        return new Location(world, cx + 0.5, y, z + 0.5, 180f, 0f);
    }

    String problem() {
        if (cy - 1 < world.getMinHeight() || cy + WALL + 1 >= world.getMaxHeight()) return "неподходящая высота Y";
        for (int x = x0 >> 4; x <= (x0 + size) >> 4; x++)
            for (int z = z0 >> 4; z <= (z0 + size) >> 4; z++) {
                Chunk ch = world.getChunkAt(x, z);
                for (var s : ch.getTileEntities())
                    if (contains(s.getLocation()))
                        return "в зоне есть сундук/табличка и т.п. на " + s.getX() + " " + s.getY() + " " + s.getZ();
                for (Entity e : ch.getEntities())
                    if ((e instanceof Hanging || e instanceof ArmorStand) && contains(e.getLocation()))
                        return "в зоне есть рамки, картины или стойки для брони";
            }
        return null;
    }

    private void set(int x, int y, int z, Material m) {
        world.getBlockAt(x0 + x, y, z0 + z).setType(m, false);
    }

    void build(int fakes) throws Exception {
        List<String> save = new ArrayList<>();
        save.add(world.getName());
        for (int x = x0; x < x0 + size; x++)
            for (int z = z0; z < z0 + size; z++)
                for (int y = cy - 1; y <= cy + WALL; y++)
                    save.add(x + ";" + y + ";" + z + ";" + world.getBlockAt(x, y, z).getBlockData().getAsString());
        plugin.getDataFolder().mkdirs();
        Files.write(new File(plugin.getDataFolder(), "maze-backup.txt").toPath(), save, StandardCharsets.UTF_8);

        Random r = new Random();
        boolean[][] wall = new boolean[size][size];
        for (int x = 0; x < size; x++)
            for (int z = 0; z < size; z++) wall[x][z] = x % 4 == 0 || z % 4 == 0;

        // генерация лабиринта обходом в глубину от входа
        boolean[][] seen = new boolean[cells][cells];
        int[][] dist = new int[cells][cells];
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{cells / 2, cells - 1});
        seen[cells / 2][cells - 1] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!stack.isEmpty()) {
            int[] c = stack.peek();
            List<int[]> next = new ArrayList<>();
            for (int[] d : dirs) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (x >= 0 && z >= 0 && x < cells && z < cells && !seen[x][z]) next.add(new int[]{x, z});
            }
            if (next.isEmpty()) { stack.pop(); continue; }
            int[] n = next.get(r.nextInt(next.size()));
            seen[n[0]][n[1]] = true;
            dist[n[0]][n[1]] = dist[c[0]][c[1]] + 1;
            carve(wall, c[0], c[1], n[0] - c[0], n[1] - c[1]);
            stack.push(n);
        }
        // лишние проходы, чтобы были петли и обманные пути
        for (int i = 0; i < cells * 2; i++)
            carve(wall, r.nextInt(cells - 1), r.nextInt(cells - 1), i % 2, 1 - i % 2);

        for (int x = 0; x < size; x++)
            for (int z = 0; z < size; z++) {
                set(x, cy - 1, z, x % 4 == 2 && z % 4 == 2 && (x + z) % 8 == 0 ? Material.SEA_LANTERN
                        : r.nextInt(4) == 0 ? Material.SNOW_BLOCK : Material.PACKED_ICE);
                for (int y = cy; y < cy + WALL; y++)
                    set(x, y, z, !wall[x][z] ? Material.AIR
                            : y == cy + WALL - 1 ? Material.SNOW_BLOCK
                            : r.nextInt(5) == 0 ? Material.PACKED_ICE : Material.BLUE_ICE);
                set(x, cy + WALL, z, Material.BARRIER);
            }
        door(Material.IRON_BARS);

        List<int[]> spots = new ArrayList<>();
        for (int x = 0; x < cells; x++)
            for (int z = 0; z < cells; z++)
                if (x != cells / 2 || z != cells - 1) spots.add(new int[]{x, z});
        // настоящий сундук — среди самой дальней четверти от входа
        spots.sort(Comparator.comparingInt((int[] s) -> dist[s[0]][s[1]]).reversed());
        int[] real = spots.remove(r.nextInt(spots.size() / 4));
        realChest = chest(real);
        Collections.shuffle(spots, r);
        Material[] junk = {Material.SNOWBALL, Material.STICK, Material.ROTTEN_FLESH, Material.DEAD_BUSH,
                Material.BONE, Material.ICE, Material.BOWL};
        for (int i = 0; i < Math.min(fakes, spots.size()); i++) {
            Chest state = (Chest) chest(spots.get(i)).getState();
            for (int k = 0; k < 3; k++)
                state.getSnapshotInventory().setItem(r.nextInt(27), new ItemStack(junk[r.nextInt(junk.length)], 1 + r.nextInt(3)));
            state.update();
        }
    }

    private void carve(boolean[][] wall, int cellX, int cellZ, int dx, int dz) {
        for (int i = 1; i <= 3; i++) {
            if (dx != 0) wall[cellX * 4 + (dx > 0 ? 4 : 0)][cellZ * 4 + i] = false;
            else wall[cellX * 4 + i][cellZ * 4 + (dz > 0 ? 4 : 0)] = false;
        }
    }

    private Block chest(int[] cell) {
        Block b = world.getBlockAt(x0 + cell[0] * 4 + 2, cy, z0 + cell[1] * 4 + 2);
        b.setType(Material.CHEST, false);
        return b;
    }

    private void door(Material m) {
        for (int i = 1; i <= 3; i++)
            for (int y = cy; y < cy + WALL - 1; y++) set(cells / 2 * 4 + i, y, size - 1, m);
    }

    void openDoor() {
        door(Material.AIR);
        world.playSound(exit(), Sound.BLOCK_IRON_DOOR_OPEN, 4f, 0.6f);
    }

    static void restore(IceMazePlugin plugin) {
        File file = new File(plugin.getDataFolder(), "maze-backup.txt");
        if (!file.exists()) return;
        try {
            List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            World w = Bukkit.getWorld(lines.get(0));
            if (w == null) { plugin.getLogger().severe("Мир не загружен, копия сохранена."); return; }
            for (String line : lines.subList(1, lines.size())) {
                String[] s = line.split(";", 4);
                Block b = w.getBlockAt(Integer.parseInt(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
                // очищаем сундуки, чтобы хлам и копия награды не выпали
                if (b.getState(false) instanceof Chest chest) chest.getBlockInventory().clear();
                b.setBlockData(Bukkit.createBlockData(s[3]), false);
            }
            file.delete();
        } catch (Exception e) {
            plugin.getLogger().severe("Ошибка восстановления: " + e);
        }
    }
}
