package com.seaweed.grandatlas.api;

import net.minecraft.core.BlockPos;

/**
 * A named anchor point a region exposes: where something is built or placed (a campfire, a building lot).
 *
 * @param name   the socket's name in its region type
 * @param on     where its type asked for it: {@code center}, {@code surface}, or a carved place such as
 *               {@code cave_wall} (until the carvers come, carved places fall back to a level spot)
 * @param pos    the first air block over the planned ground (before trees and structures)
 * @param region the id of the region that owns it ({@link RegionInfo#id})
 */
public record RegionSocket(String name, String on, BlockPos pos, long region) {}
