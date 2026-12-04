package com.seaweed.grandatlas.api;

import net.minecraft.resources.ResourceLocation;

/**
 * One region of a level's region map (docs/REGIONS_PLAN.md), as {@link GrandAtlasRegions} reports it.
 *
 * @param index      its number in the map: stable for a given seed and config, parents before children
 * @param type       its region type ({@code data/<ns>/grandatlas/region/<path>.json})
 * @param depth      0 at the top level
 * @param parent     its parent's index, or -1
 * @param centerX    the footprint's centre
 * @param centerZ    the footprint's centre
 * @param length     the footprint's length in blocks (it is a rotated ellipse with a wobbled edge)
 * @param width      its width
 * @param angle      the direction of its length, radians from +x toward +z
 * @param minX       a box round the whole footprint
 * @param minZ       a box round the whole footprint
 * @param maxX       a box round the whole footprint
 * @param maxZ       a box round the whole footprint
 * @param nameSeed   a seed that stays the same for this region on every machine, for names and the like
 * @param closestFit true if no spot fitted its land rules and the closest fit was used (guarantees only)
 */
public record RegionInfo(int index, ResourceLocation type, int depth, int parent, double centerX, double centerZ,
                         double length, double width, double angle, int minX, int minZ, int maxX, int maxZ,
                         long nameSeed, boolean closestFit) {}
