package org.openstreetmap.josm.plugins.openaddresses.conflate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openstreetmap.josm.data.osm.BBox;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.data.osm.Relation;
import org.openstreetmap.josm.data.osm.RelationMember;
import org.openstreetmap.josm.data.osm.Way;
import org.openstreetmap.josm.gui.progress.ProgressMonitor;

/**
 * Compares OpenAddresses building footprints with OSM buildings. A footprint counts as mapped
 * when its centre falls inside an OSM building, or an OSM building's centre falls inside it.
 */
public final class BuildingMatcher {
    private static final double CELL = 0.001;
    private static final double METRES_PER_LAT = 110_540;

    /**
     * Outer ring of a building in degrees, with its area-weighted centre and area in square metres.
     */
    record Footprint(OsmPrimitive primitive, double[] lon, double[] lat, double centreLon, double centreLat, double area) {
        boolean contains(double x, double y) {
            boolean inside = false;
            for (int i = 0, j = lon.length - 1; i < lon.length; j = i++) {
                if ((lat[i] > y) != (lat[j] > y)
                        && x < (lon[j] - lon[i]) * (y - lat[i]) / (lat[j] - lat[i]) + lon[i]) {
                    inside = !inside;
                }
            }
            return inside;
        }

        boolean overlaps(Footprint other) {
            return contains(other.centreLon, other.centreLat) || other.contains(centreLon, centreLat);
        }
    }

    private BuildingMatcher() {
    }

    public static Result match(DataSet oa, DataSet osm, ProgressMonitor monitor) {
        Map<Long, List<Footprint>> grid = new HashMap<>();
        Areas areas;
        osm.getReadLock().lock();
        try {
            areas = new Areas(osm);
            for (Footprint footprint : footprints(osm)) {
                cells(footprint).forEach(cell -> grid.computeIfAbsent(cell, k -> new ArrayList<>()).add(footprint));
            }
        } finally {
            osm.getReadLock().unlock();
        }

        List<Issue> issues = new ArrayList<>();
        int compared = 0;
        int matched = 0;
        for (Footprint footprint : footprints(oa)) {
            if (monitor != null && monitor.isCanceled()) {
                return null;
            }
            if (!areas.contains(footprint.centreLat, footprint.centreLon)) {
                continue;
            }
            compared++;
            boolean found = false;
            for (long cell : cells(footprint)) {
                for (Footprint candidate : grid.getOrDefault(cell, List.of())) {
                    if (footprint.overlaps(candidate)) {
                        found = true;
                        break;
                    }
                }
                if (found) {
                    break;
                }
            }
            if (found) {
                matched++;
            } else {
                issues.add(new Issue(Issue.Type.BUILDING_MISSING, List.of(footprint.primitive), List.of(), "",
                    footprint.area, 0, ""));
            }
        }
        issues.sort(Comparator.comparingDouble(Issue::length).reversed());
        return new Result(issues, compared, matched);
    }

    private static boolean isBuilding(OsmPrimitive primitive) {
        return primitive.isUsable() && primitive.hasKey("building") && !"no".equals(primitive.get("building"));
    }

    static List<Footprint> footprints(DataSet ds) {
        List<Footprint> footprints = new ArrayList<>();
        for (Way way : ds.getWays()) {
            if (isBuilding(way) && way.isClosed()) {
                add(footprints, way, way.getNodes());
            }
        }
        for (Relation relation : ds.getRelations()) {
            if (!isBuilding(relation) || !relation.isMultipolygon()) {
                continue;
            }
            int before = footprints.size();
            for (RelationMember member : relation.getMembers()) {
                if (member.isWay() && !"inner".equals(member.getRole()) && member.getWay().isClosed()) {
                    add(footprints, relation, member.getWay().getNodes());
                }
            }
            if (footprints.size() == before) {
                box(footprints, relation);
            }
        }
        return footprints;
    }

    private static void box(List<Footprint> footprints, Relation relation) {
        BBox box = relation.getBBox();
        if (!box.isValid()) {
            return;
        }
        double[] lon = {box.getTopLeftLon(), box.getBottomRightLon(), box.getBottomRightLon(), box.getTopLeftLon()};
        double[] lat = {box.getTopLeftLat(), box.getTopLeftLat(), box.getBottomRightLat(), box.getBottomRightLat()};
        add(footprints, relation, lon, lat);
    }

    private static void add(List<Footprint> footprints, OsmPrimitive primitive, List<Node> nodes) {
        if (nodes.size() < 4 || nodes.stream().anyMatch(n -> !n.isLatLonKnown())) {
            return;
        }
        int count = nodes.size() - 1;
        double[] lon = new double[count];
        double[] lat = new double[count];
        for (int i = 0; i < count; i++) {
            lon[i] = nodes.get(i).lon();
            lat[i] = nodes.get(i).lat();
        }
        add(footprints, primitive, lon, lat);
    }

    private static void add(List<Footprint> footprints, OsmPrimitive primitive, double[] lon, double[] lat) {
        double twiceArea = 0;
        double cx = 0;
        double cy = 0;
        double meanLon = 0;
        double meanLat = 0;
        for (int i = 0, j = lon.length - 1; i < lon.length; j = i++) {
            double x0 = lon[j] - lon[0];
            double y0 = lat[j] - lat[0];
            double x1 = lon[i] - lon[0];
            double y1 = lat[i] - lat[0];
            double cross = x0 * y1 - x1 * y0;
            twiceArea += cross;
            cx += (x0 + x1) * cross;
            cy += (y0 + y1) * cross;
            meanLon += lon[i] / lon.length;
            meanLat += lat[i] / lon.length;
        }
        boolean flat = Math.abs(twiceArea) < 1e-14;
        double centreLon = flat ? meanLon : lon[0] + cx / (3 * twiceArea);
        double centreLat = flat ? meanLat : lat[0] + cy / (3 * twiceArea);
        double metresPerLon = 111_320 * Math.cos(Math.toRadians(centreLat));
        footprints.add(new Footprint(primitive, lon, lat, centreLon, centreLat,
            Math.abs(twiceArea) / 2 * metresPerLon * METRES_PER_LAT));
    }

    private static Set<Long> cells(Footprint footprint) {
        double minLon = Double.MAX_VALUE;
        double minLat = Double.MAX_VALUE;
        double maxLon = -Double.MAX_VALUE;
        double maxLat = -Double.MAX_VALUE;
        for (int i = 0; i < footprint.lon.length; i++) {
            minLon = Math.min(minLon, footprint.lon[i]);
            maxLon = Math.max(maxLon, footprint.lon[i]);
            minLat = Math.min(minLat, footprint.lat[i]);
            maxLat = Math.max(maxLat, footprint.lat[i]);
        }
        Set<Long> cells = new LinkedHashSet<>();
        for (long x = (long) Math.floor(minLon / CELL); x <= (long) Math.floor(maxLon / CELL); x++) {
            for (long y = (long) Math.floor(minLat / CELL); y <= (long) Math.floor(maxLat / CELL); y++) {
                cells.add((x << 32) ^ (y & 0xffffffffL));
            }
        }
        return cells;
    }
}
