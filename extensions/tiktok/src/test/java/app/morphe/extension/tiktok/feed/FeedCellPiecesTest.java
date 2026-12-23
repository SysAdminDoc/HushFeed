/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The diagnostics export's list of the pieces TikTok wanted on the videos it showed (#777). */
public class FeedCellPiecesTest {
    private static final class FollowButtonFFPTrigger { }
    private static final class AIGCBottomLabelTriggerAssem { }
    private static final class FeedSearchBottomBarAssemTriggerV2 { }
    private static final class VideoRelationBtnTrigger { }
    private static final class Trigger { }

    @Before public void clear() {
        FeedCellPieces.resetForTests();
    }

    @After public void clearAgain() {
        FeedCellPieces.resetForTests();
    }

    private static void answers(Object trigger, int yes, int no) {
        for (int i = 0; i < yes; i++) FeedCellPieces.answered(trigger, 1);
        for (int i = 0; i < no; i++) FeedCellPieces.answered(trigger, 0);
    }

    @Test public void onlyAYesIsCountedAndTheRarestLeads() {
        answers(new AIGCBottomLabelTriggerAssem(), 5, 3);
        // Two cells' triggers of one kind are one piece.
        answers(new FollowButtonFFPTrigger(), 1, 0);
        answers(new FollowButtonFFPTrigger(), 1, 7);
        answers(new VideoRelationBtnTrigger(), 0, 40);
        FeedCellPieces.answered(null, 1);
        assertEquals(List.of("FollowButtonFFP 2, AIGCBottomLabel 5"), FeedCellPieces.sectionForTests().lines());
    }

    @Test public void aNameLosesOnlyTheWordsTheyAllEndIn() {
        assertEquals("AIGCBottomLabel", FeedCellPieces.name(AIGCBottomLabelTriggerAssem.class));
        assertEquals("FeedSearchBottomBarV2", FeedCellPieces.name(FeedSearchBottomBarAssemTriggerV2.class));
        assertEquals("VideoRelationBtn", FeedCellPieces.name(VideoRelationBtnTrigger.class));
        // Nothing left to tell pieces apart by: the whole name stays.
        assertEquals("Trigger", FeedCellPieces.name(Trigger.class));
    }

    @Test public void nothingWantedReadsAsNothing() {
        answers(new FollowButtonFFPTrigger(), 0, 4);
        assertTrue(FeedCellPieces.sectionForTests().lines().isEmpty());
    }
}
