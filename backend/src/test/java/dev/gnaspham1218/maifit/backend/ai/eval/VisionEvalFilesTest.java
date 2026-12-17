package dev.gnaspham1218.maifit.backend.ai.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisionEvalFilesTest {

    private static final String LABELS = "photo,food,preparation,grams,includes_bone,original_text\n";

    @Test
    void readsLabelsWithMixesAndQuotedCommas() {
        List<VisionEvalLabel> labels = VisionEvalFiles.labels("﻿" + LABELS
                + "001.jpg,Cà rốt + Dưa chuột,BOILED,155,false,cải đỏ\r\n"
                + "030.jpg,Cánh gà,,100.5,true,\"cánh gà (phần gần mình, chưa trừ xương)\"\r\n");

        assertEquals(List.of("Cà rốt", "Dưa chuột"), labels.get(0).foods());
        assertEquals(100.5, labels.get(1).grams());
        assertTrue(labels.get(1).includesBone());
    }

    @Test
    void readsPhotosWithAndWithoutAMask() {
        List<VisionEvalPhoto> photos = VisionEvalFiles.photos("photo,split,has_utensil,crop_y,mask\n"
                + "001.jpg,dev,true,124,618 1672 362 131\n002.jpg,test,false,433,\n");

        assertEquals(new VisionEvalPhoto.Box(618, 1672, 362, 131), photos.get(0).mask());
        assertNull(photos.get(1).mask());
        assertEquals(433, photos.get(1).cropY());
    }

    @Test
    void readsAcceptedNames() {
        assertEquals(Set.of("Cá thu", "cá biển"),
                VisionEvalFiles.acceptedNames("food,accepted\nCá nục,Cá thu;cá biển\n").get("Cá nục"));
    }

    @Test
    void aMistakeNamesTheLine() {
        Exception missingCell = assertThrows(IllegalArgumentException.class,
                () -> VisionEvalFiles.labels(LABELS + "001.jpg,Gạo tẻ,BOILED,320,false\n"));
        assertTrue(missingCell.getMessage().startsWith("labels.csv line 2"));

        Exception badGrams = assertThrows(IllegalArgumentException.class,
                () -> VisionEvalFiles.labels(LABELS + "001.jpg,Gạo tẻ,BOILED,320g,false,cơm\n"));
        assertEquals("labels.csv line 2: grams must be a number above 0", badGrams.getMessage());
    }
}
