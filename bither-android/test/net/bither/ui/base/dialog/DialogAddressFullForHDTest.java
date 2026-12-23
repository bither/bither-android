package net.bither.ui.base.dialog;

import net.bither.bitherj.core.AbstractHD.PathType;
import net.bither.bitherj.core.HDAccount.HDAccountAddress;
import net.bither.bitherj.core.In;
import net.bither.bitherj.core.Tx;
import net.bither.bitherj.utils.Utils;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class DialogAddressFullForHDTest {
    private static final String OWN = "3JvL6Ymt8MVWiCNHC7oWU6nLeHNJKLZGLN";
    private final HDAccountAddress own = new HDAccountAddress(OWN, null, PathType.EXTERNAL_BIP49_PATH,
            0, true, true, 1);

    @Test public void mixedReceiptExcludesEveryOccurrenceOfTheOwnedAddress() {
        byte[] script = Utils.hexStringToByteArray("160014751e76e8199196d454941c45d1b3a323f1433bd6");
        In first = new In();
        In second = new In();
        first.setInSignature(script);
        second.setInSignature(script);
        Tx receipt = new Tx();
        receipt.setTxHash(new byte[32]);
        receipt.setIns(Arrays.asList(new In(), first, second));

        List<String> inputs = receipt.getInAddresses();
        assertEquals(Arrays.asList(OWN, OWN), inputs);
        assertEquals(Collections.emptyList(),
                DialogAddressFullForHD.AddressFilter.foreignAddresses(inputs, Collections.singletonList(own)));
    }

    @Test public void repeatedForeignAddressesKeepTheirOrderAndMultiplicity() {
        List<String> outputs = Arrays.asList("first", OWN, "second", OWN, "first");
        assertEquals(Arrays.asList("first", "second", "first"),
                DialogAddressFullForHD.AddressFilter.foreignAddresses(outputs, Collections.singletonList(own)));
    }
}
