package com.teammoeg.frostedheart.content.space.communications;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
/** Initial directory; callers may supply their own entries to the communications page. */
public final class StationDirectory {
    private StationDirectory() {}
    public static java.util.Optional<StationContact> find(String id) { return initialContacts().stream().filter(station->station.id().equals(id)).findFirst(); }
    public static List<StationContact> initialContacts() {
        return List.of(new StationContact("columbiat", "Columbiat", "columbiat",
            new ResourceLocation("frostedheart", "textures/gui/radio/station-side.png"), -0.7, true));
    }
}
