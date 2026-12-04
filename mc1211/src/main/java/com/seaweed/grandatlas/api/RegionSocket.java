package com.seaweed.grandatlas.api;

import net.minecraft.core.BlockPos;

/**
 * A named anchor point a region exposes (REG-33): where Floorbound builds a dungeon entrance, a town
 * centre, a building lot.
 *
 * @param name   the socket's name in its region type ({@code dungeon_entrance})
 * @param on     where its type asked for it: {@code center}, {@code surface}, or a carved place such as
 *               {@code cave_wall}. Until the carvers come (phase R3) carved places fall back to a level spot.
 * @param pos    the block to build on: the first air block over the planned ground (before trees and structures)
 * @param region the index of the region that owns it ({@link RegionInfo#index})
 */
public record RegionSocket(String name, String on, BlockPos pos, int region) {}
