package org.openstreetmap.josm.plugins.openaddresses;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.Action;

import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;
import org.openstreetmap.josm.plugins.openaddresses.conflate.CompareAction;

/**
 * Upload-blocked reference layer holding one OpenAddresses source.
 */
public class OpenAddressesLayer extends OsmDataLayer {
    private final Source source;

    public OpenAddressesLayer(DataSet data, Source source) {
        super(data, source.layerName(), null);
        this.source = source;
        setUploadDiscouraged(true);
    }

    public Source getSource() {
        return source;
    }

    public boolean isComparable() {
        return source.layer() != Layer.PARCELS;
    }

    @Override
    public Action[] getMenuEntries() {
        List<Action> entries = new ArrayList<>();
        if (isComparable()) {
            entries.add(new CompareAction(this));
            entries.add(SeparatorLayerAction.INSTANCE);
        }
        entries.addAll(Arrays.asList(super.getMenuEntries()));
        return entries.toArray(new Action[0]);
    }
}
