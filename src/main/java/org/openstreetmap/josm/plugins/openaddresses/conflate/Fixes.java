package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openstreetmap.josm.command.AddPrimitivesCommand;
import org.openstreetmap.josm.command.ChangePropertyCommand;
import org.openstreetmap.josm.command.Command;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.data.osm.PrimitiveData;
import org.openstreetmap.josm.data.osm.PrimitiveId;
import org.openstreetmap.josm.data.osm.Relation;
import org.openstreetmap.josm.data.osm.Way;
import org.openstreetmap.josm.plugins.openaddresses.Layer;
import org.openstreetmap.josm.plugins.openaddresses.TagMapper;

/**
 * Undoable edits to the OSM layer that resolve an {@link Issue}.
 */
public final class Fixes {
    private Fixes() {
    }

    /**
     * Copies the issue's OpenAddresses features into the OSM dataset as new, unconnected objects.
     * {@code oa:} tags are dropped and street names are rewritten in OSM style.
     */
    public static Command copyToOsm(Issue issue, DataSet osm) {
        List<PrimitiveData> data = new ArrayList<>();
        List<PrimitiveData> copied = new ArrayList<>();
        Set<PrimitiveId> seen = new HashSet<>();

        for (OsmPrimitive primitive : issue.oa()) {
            if (!primitive.isUsable() || osm.getPrimitiveById(primitive) != null) {
                continue;
            }
            List<OsmPrimitive> children = new ArrayList<>();
            if (primitive instanceof Way way) {
                children.addAll(way.getNodes());
            } else if (primitive instanceof Relation relation) {
                for (OsmPrimitive member : relation.getMemberPrimitivesList()) {
                    if (member instanceof Way way) {
                        children.addAll(way.getNodes());
                    }
                    children.add(member);
                }
            }
            for (OsmPrimitive child : children) {
                if (seen.add(child.getPrimitiveId()) && osm.getPrimitiveById(child) == null) {
                    PrimitiveData childData = child.save();
                    childData.setKeys(child instanceof Node ? Map.of() : osmTags(child.getKeys(), null));
                    data.add(childData);
                }
            }
            if (seen.add(primitive.getPrimitiveId())) {
                PrimitiveData primitiveData = primitive.save();
                primitiveData.setKeys(osmTags(primitive.getKeys(), issue.type().layer()));
                data.add(primitiveData);
                copied.add(primitiveData);
            }
        }
        if (copied.isEmpty()) {
            return null;
        }
        return new AddPrimitivesCommand(data, copied, osm) {
            @Override
            public String getDescriptionText() {
                return tr("Copy from OpenAddresses: {0}", issue);
            }
        };
    }

    static Map<String, String> osmTags(Map<String, String> oaTags, Layer layer) {
        Map<String, String> tags = new LinkedHashMap<>();
        oaTags.forEach((key, value) -> {
            if (!key.startsWith(TagMapper.PREFIX)) {
                tags.put(key, "name".equals(key) || "addr:street".equals(key) ? RoadNames.suggest(value) : value);
            }
        });
        if (layer == Layer.ROADS) {
            tags.putIfAbsent("highway", "road");
        }
        return tags;
    }

    /**
     * Sets the road name or address street, depending on the issue type, on every matched OSM object.
     */
    public static Command applyName(Issue issue, String name) {
        String key = issue.type().nameKey();
        List<OsmPrimitive> targets = issue.osm().stream().filter(OsmPrimitive::isUsable).toList();
        return key == null || targets.isEmpty() ? null : new ChangePropertyCommand(targets, key, name);
    }
}
