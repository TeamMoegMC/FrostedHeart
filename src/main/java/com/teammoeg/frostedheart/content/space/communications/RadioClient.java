package com.teammoeg.frostedheart.content.space.communications;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
/** Client-only entry point, kept out of common item initialization. */
public final class RadioClient {
    private RadioClient() {}
    public static void open() { StationCreditClient.reset(); CUIScreenWrapper.open(new RadioTabletScreen(new StationCommunicationsPage(StationDirectory.initialContacts()))); }
}
