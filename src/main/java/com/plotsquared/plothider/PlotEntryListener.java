/*
 * PlotHider, an addon to hide plots for the PlotSquared plugin for Minecraft.
 * Copyright (C) IntellectualSites <https://intellectualsites.com>
 * Copyright (C) IntellectualSites team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.plotsquared.plothider;

import com.plotsquared.bukkit.util.BukkitUtil;
import com.plotsquared.core.configuration.caption.TranslatableCaption;
import com.plotsquared.core.location.Location;
import com.plotsquared.core.player.PlotPlayer;
import com.plotsquared.core.plot.Plot;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Keeps players out of plots that are hidden from them. The client sees air where the server still has blocks,
 * so players inside such a plot would constantly fall and be moved back.
 */
public class PlotEntryListener implements Listener {

    private final Plugin plugin;

    public PlotEntryListener(Plugin plugin) {
        this.plugin = plugin;
    }

    // Runs before PlotSquared, so it does not handle an entry that is going to be cancelled.
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (isEntryBlocked(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (isEntryBlocked(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onVehicleMove(VehicleMoveEvent event) {
        for (Entity passenger : List.copyOf(event.getVehicle().getPassengers())) {
            if (passenger instanceof Player player && isEntryBlocked(player, event.getFrom(), event.getTo())) {
                // This event can't be cancelled.
                player.leaveVehicle();
                player.teleport(event.getFrom());
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // The plot might have been hidden while the player was offline.
        moveOutLater(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        moveOutLater(event.getPlayer());
    }

    /**
     * Moves all players out of plots that are hidden from them.
     */
    public void moveOutAllLater() {
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::moveOut));
    }

    private void moveOutLater(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                moveOut(player);
            }
        });
    }

    private void moveOut(Player player) {
        PlotPlayer<?> plotPlayer = BukkitUtil.adapt(player);
        Plot plot = BukkitUtil.adapt(player.getLocation()).getOwnedPlot();
        if (!isHiddenFrom(plot, plotPlayer)) {
            return;
        }
        plot.getBasePlot(false).getSide(side -> {
            Location target = findVisible(plotPlayer, side);
            if (target == null || !player.isOnline()) {
                return;
            }
            if (player.getGameMode() == GameMode.SPECTATOR) {
                plotPlayer.stopSpectating();
            }
            player.leaveVehicle();
            plotPlayer.teleport(target);
            plotPlayer.sendMessage(TranslatableCaption.of(PlotHiderPlugin.PLOT_HIDER_NAMESPACE, "hide.moved_out"));
        });
    }

    /**
     * Returns the road next to the plot, or a world spawn if that location is hidden as well.
     */
    private static Location findVisible(PlotPlayer<?> player, Location side) {
        Location worldSpawn = BukkitUtil.adapt(BukkitUtil.getWorld(side.getWorldName()).getSpawnLocation());
        Location mainSpawn = BukkitUtil.adapt(Bukkit.getWorlds().get(0).getSpawnLocation());
        for (Location location : List.of(side, worldSpawn, mainSpawn)) {
            if (!isHiddenFrom(location.getOwnedPlot(), player)) {
                return location;
            }
        }
        return null;
    }

    private static boolean isEntryBlocked(Player player, org.bukkit.Location from, org.bukkit.Location to) {
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ() && from.getWorld() == to.getWorld()) {
            return false;
        }
        PlotPlayer<?> plotPlayer = BukkitUtil.adapt(player);
        Plot target = BukkitUtil.adapt(to).getOwnedPlot();
        if (!isHiddenFrom(target, plotPlayer)) {
            return false;
        }
        // Don't lock players in who are already inside.
        Plot source = BukkitUtil.adapt(from).getOwnedPlot();
        if (source != null && source.getBasePlot(false).equals(target.getBasePlot(false))) {
            return false;
        }
        plotPlayer.sendActionBar(TranslatableCaption.of(PlotHiderPlugin.PLOT_HIDER_NAMESPACE, "hide.no_enter"));
        return true;
    }

    /**
     * Only considers the flag. PlotSquared itself keeps denied players out.
     */
    private static boolean isHiddenFrom(Plot plot, PlotPlayer<?> player) {
        return plot != null && plot.getFlag(HideFlag.class) && !plot.isAdded(player.getUUID())
                && !player.hasPermission("plots.plothider.bypass");
    }

}
