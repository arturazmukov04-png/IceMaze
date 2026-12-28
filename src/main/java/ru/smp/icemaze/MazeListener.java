package ru.smp.icemaze;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;

public class MazeListener implements Listener {
    private final IceMazePlugin plugin;

    MazeListener(IceMazePlugin plugin) { this.plugin = plugin; }

    private boolean in(Location l) { return plugin.maze != null && plugin.maze.contains(l); }
    private boolean in(Block b) { return in(b.getLocation()); }

    @EventHandler public void onBreak(BlockBreakEvent e) { if (in(e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (in(e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onBucket(PlayerBucketEmptyEvent e) { if (in(e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onFlow(BlockFromToEvent e) { if (in(e.getToBlock())) e.setCancelled(true); }
    @EventHandler public void onIgnite(BlockIgniteEvent e) { if (in(e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onMelt(BlockFadeEvent e) { if (in(e.getBlock())) e.setCancelled(true); }
    @EventHandler public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(this::in); }
    @EventHandler public void onBlockExplode(BlockExplodeEvent e) { e.blockList().removeIf(this::in); }
    @EventHandler public void onSpawn(CreatureSpawnEvent e) { if (in(e.getLocation())) e.setCancelled(true); }

    @EventHandler public void onPiston(BlockPistonExtendEvent e) {
        if (in(e.getBlock()) || e.getBlocks().stream().anyMatch(b -> in(b.getRelative(e.getDirection()))))
            e.setCancelled(true);
    }

    // PvP выключено: прямые удары, стрелы, взрывы
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !in(victim.getLocation())) return;
        Object src = e.getDamager() instanceof Projectile p ? p.getShooter() : e.getDamager();
        var cause = e.getCause();
        if (src instanceof Player || cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) e.setCancelled(true);
    }

    @EventHandler public void onSplash(PotionSplashEvent e) {
        if (!(e.getPotion().getShooter() instanceof Player thrower)) return;
        for (var target : e.getAffectedEntities())
            if (target instanceof Player && target != thrower && in(target.getLocation())) e.setIntensity(target, 0);
    }

    @EventHandler public void onCloud(AreaEffectCloudApplyEvent e) {
        e.getAffectedEntities().removeIf(t -> t instanceof Player && in(t.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChest(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || plugin.maze == null) return;
        if (e.getClickedBlock() == null || !e.getClickedBlock().equals(plugin.maze.realChest)) return;
        e.setCancelled(true);
        if (plugin.open && !e.getPlayer().isDead()) plugin.win(e.getPlayer());
    }

    @EventHandler public void onDeath(PlayerDeathEvent e) {
        if (!in(e.getEntity().getLocation())) return;
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler public void onTeleport(PlayerTeleportEvent e) {
        if (plugin.maze == null || plugin.ending || e.getPlayer().hasPermission("icemaze.admin")) return;
        var cause = e.getCause();
        boolean cheat = cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || cause == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT;
        // нельзя телепортироваться внутрь (/tpa, /home) и прыгать жемчугом внутри
        if (in(e.getTo()) && (cheat || !in(e.getFrom()))) e.setCancelled(true);
    }

    @EventHandler public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && in(e.getEntity().getLocation())) e.setCancelled(true);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) {
        if (in(e.getPlayer().getLocation())) e.getPlayer().teleport(plugin.maze.exit());
    }
}
