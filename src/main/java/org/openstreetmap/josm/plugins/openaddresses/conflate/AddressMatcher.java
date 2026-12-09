package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.BBox;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.gui.progress.ProgressMonitor;

/**
 * Compares OpenAddresses address points with OSM objects carrying {@code addr:housenumber}.
 */
public final class AddressMatcher {
    static final double SAME_STREET = 150;
    static final double NEAR = 30;

    private record Candidate(OsmPrimitive primitive, LatLon position, String street) {
    }

    private static final class StreetGroup {
        final String oaStreet;
        final List<OsmPrimitive> oa = new ArrayList<>();
        final List<OsmPrimitive> osm = new ArrayList<>();
        boolean directionOnly;

        StreetGroup(String oaStreet) {
            this.oaStreet = oaStreet;
        }
    }

    private AddressMatcher() {
    }

    public static Result match(Collection<Node> oaNodes, DataSet osm, ProgressMonitor monitor) {
        osm.getReadLock().lock();
        try {
            return run(oaNodes, index(osm), new Areas(osm), monitor);
        } finally {
            osm.getReadLock().unlock();
        }
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    static String number(String value) {
        return value.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static Map<String, List<Candidate>> index(DataSet osm) {
        Map<String, List<Candidate>> index = new HashMap<>();
        for (OsmPrimitive primitive : osm.allNonDeletedCompletePrimitives()) {
            String numbers = primitive.get("addr:housenumber");
            if (numbers == null) {
                continue;
            }
            LatLon position;
            if (primitive instanceof Node node) {
                position = node.getCoor();
            } else {
                BBox box = primitive.getBBox();
                position = box.isValid() ? box.getCenter() : null;
            }
            if (position == null) {
                continue;
            }
            Candidate candidate = new Candidate(primitive, position, text(primitive.get("addr:street")));
            for (String part : numbers.split("[;,]")) {
                if (!part.isBlank()) {
                    index.computeIfAbsent(number(part), k -> new ArrayList<>()).add(candidate);
                }
            }
        }
        return index;
    }

    private static Result run(Collection<Node> oaNodes, Map<String, List<Candidate>> index, Areas areas, ProgressMonitor monitor) {
        Map<String, StreetGroup> missing = new LinkedHashMap<>();
        Map<String, StreetGroup> differing = new LinkedHashMap<>();
        int compared = 0;
        int matched = 0;

        for (Node oa : oaNodes) {
            if (monitor != null && monitor.isCanceled()) {
                return null;
            }
            String number = text(oa.get("addr:housenumber"));
            if (!oa.isUsable() || !oa.isLatLonKnown() || number.isEmpty() || !areas.contains(oa.lat(), oa.lon())) {
                continue;
            }
            compared++;
            String street = text(oa.get("addr:street"));

            boolean found = false;
            Candidate other = null;
            double otherDistance = Double.MAX_VALUE;
            for (Candidate candidate : index.getOrDefault(number(number), List.of())) {
                double distance = oa.greatCircleDistance(candidate.position);
                if (distance > SAME_STREET) {
                    continue;
                }
                if (street.isEmpty() || candidate.street.isEmpty()) {
                    found = distance <= NEAR;
                } else if (RoadNames.same(street, candidate.street)) {
                    found = true;
                } else if (distance <= NEAR && distance < otherDistance) {
                    other = candidate;
                    otherDistance = distance;
                }
                if (found) {
                    break;
                }
            }

            if (found) {
                matched++;
            } else if (other != null) {
                String key = RoadNames.normalize(street) + "|" + other.street;
                StreetGroup group = differing.computeIfAbsent(key, k -> new StreetGroup(street));
                group.oa.add(oa);
                if (!group.osm.contains(other.primitive)) {
                    group.osm.add(other.primitive);
                }
                group.directionOnly = RoadNames.directionOnly(RoadNames.normalize(street), RoadNames.normalize(other.street));
            } else {
                missing.computeIfAbsent(RoadNames.normalize(street), k -> new StreetGroup(street)).oa.add(oa);
            }
        }

        List<Issue> issues = new ArrayList<>();
        for (StreetGroup group : missing.values()) {
            issues.add(new Issue(Issue.Type.ADDRESS_MISSING, group.oa, List.of(), group.oaStreet, group.oa.size(), 0, ""));
        }
        for (StreetGroup group : differing.values()) {
            issues.add(new Issue(Issue.Type.ADDRESS_STREET, group.oa, group.osm, group.oaStreet, group.oa.size(), 0,
                group.directionOnly ? tr("direction only") : ""));
        }
        issues.sort(Comparator.comparing(Issue::type)
            .thenComparing(Comparator.comparingDouble(Issue::length).reversed()));
        return new Result(issues, compared, matched);
    }
}
