package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.openstreetmap.josm.tools.I18n.marktr;
import static org.openstreetmap.josm.tools.I18n.tr;
import static org.openstreetmap.josm.tools.I18n.trn;

import java.util.List;

import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.plugins.openaddresses.Layer;

/**
 * One finding from comparing OpenAddresses data with OSM.
 *
 * @param oa the OpenAddresses features involved
 * @param osm the matched OSM objects, empty when OSM has nothing there
 * @param oaName OpenAddresses road or street name, may be empty
 * @param length metres of road, number of addresses or square metres of building involved
 * @param value  coverage fraction for missing roads, mean offset in metres for geometry
 */
public record Issue(Type type, List<OsmPrimitive> oa, List<OsmPrimitive> osm, String oaName, double length, double value, String note) {
    public enum Type {
        MISSING(Layer.ROADS, marktr("Road missing from OSM")),
        PARTIAL(Layer.ROADS, marktr("Road partly missing from OSM")),
        NAME_MISSING(Layer.ROADS, marktr("Road name missing in OSM")),
        NAME_DIFFERENT(Layer.ROADS, marktr("Road name differs")),
        GEOMETRY(Layer.ROADS, marktr("Road geometry differs")),
        ADDRESS_MISSING(Layer.ADDRESSES, marktr("Addresses missing from OSM")),
        ADDRESS_STREET(Layer.ADDRESSES, marktr("Address street differs")),
        BUILDING_MISSING(Layer.BUILDINGS, marktr("Building missing from OSM"));

        private final Layer layer;
        private final String label;

        Type(Layer layer, String label) {
            this.layer = layer;
            this.label = label;
        }

        public Layer layer() {
            return layer;
        }

        public String label() {
            return label;
        }

        /** The OSM key that {@link Fixes#applyName} writes, null when the type has no name fix. */
        public String nameKey() {
            return switch (this) {
                case NAME_MISSING, NAME_DIFFERENT -> "name";
                case ADDRESS_STREET -> "addr:street";
                default -> null;
            };
        }
    }

    public String osmName() {
        String key = type == Type.ADDRESS_STREET ? "addr:street" : "name";
        return osm.isEmpty() || osm.get(0).get(key) == null ? "" : osm.get(0).get(key);
    }

    private String displayName() {
        return oaName.isEmpty() ? tr("(unnamed)") : oaName;
    }

    private String addresses() {
        return trn("{0} address", "{0} addresses", oa.size(), oa.size());
    }

    @Override
    public String toString() {
        String text = switch (type) {
            case MISSING -> tr("{0} – {1} m", displayName(), Math.round(length));
            case PARTIAL -> tr("{0} – {1} m, {2}% in OSM", displayName(), Math.round(length), Math.round(value * 100));
            case NAME_MISSING -> tr("{0} – unnamed {1}", displayName(), osm.get(0).get("highway"));
            case NAME_DIFFERENT -> tr("{0} – OSM: {1}", displayName(), osmName());
            case GEOMETRY -> tr("{0} – {1} m apart on average",
                oaName.isEmpty() ? (osmName().isEmpty() ? tr("(unnamed)") : osmName()) : oaName,
                String.format("%.1f", value));
            case ADDRESS_MISSING -> tr("{0} – {1}", oaName.isEmpty() ? tr("(no street)") : oaName, addresses());
            case ADDRESS_STREET -> tr("{0} – OSM: {1}, {2}", displayName(), osmName(), addresses());
            case BUILDING_MISSING -> tr("{0} m²", Math.round(length));
        };
        return note.isEmpty() ? text : text + " (" + note + ")";
    }
}
