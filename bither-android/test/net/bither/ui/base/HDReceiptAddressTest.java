package net.bither.ui.base;

import net.bither.bitherj.core.In;
import net.bither.bitherj.core.Tx;
import net.bither.bitherj.utils.Utils;
import net.bither.ui.base.dialog.DialogAddressFullForHD;

import org.junit.Test;

import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.Scanner;

import static org.junit.Assert.*;

public class HDReceiptAddressTest {
    @Test public void detailsDoNotDependOnThePeerLookup() throws Exception {
        // Check the compiled dialog, including its worker entry point, without starting Android.
        try (InputStream code = DialogAddressFullForHD.class.getResourceAsStream("DialogAddressFullForHD.class");
             Scanner scanner = new Scanner(code, "ISO-8859-1").useDelimiter("\\A")) {
            String dialog = scanner.next();
            assertFalse(dialog.contains("lookupMissingAddresses"));
            assertFalse(dialog.contains("lookupWitnessInputs"));
        }
    }

    @Test public void unknownInputDoesNotHideALocallyStoredSegwitSenderOnReopen() {
        Tx receipt = new Tx();
        receipt.setBlockNo(950000);
        receipt.setTxHash(new byte[32]);
        In missing = new In();
        In saved = new In();
        saved.setInSignature(Utils.hexStringToByteArray("0014751e76e8199196d454941c45d1b3a323f1433bd6"));
        receipt.setIns(Arrays.asList(missing, saved));

        for (int open = 0; open < 2; open++) {
            assertNull(missing.getFromAddress());
            assertEquals(Collections.singletonList("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"),
                    receipt.getInAddresses());
        }
    }
}
