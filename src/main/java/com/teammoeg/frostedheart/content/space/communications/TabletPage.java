package com.teammoeg.frostedheart.content.space.communications;
import com.teammoeg.chorda.client.cui.base.UILayer;
/** A replaceable terminal page. Implementations own content and interaction, never the tablet shell. */
public interface TabletPage {
    String id();
    UILayer createContent(RadioTabletScreen shell);
}
