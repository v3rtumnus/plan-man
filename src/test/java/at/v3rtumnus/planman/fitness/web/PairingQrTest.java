package at.v3rtumnus.planman.fitness.web;

import io.nayuki.qrcodegen.QrCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PairingQrTest {

    @Test
    void svgOfTheLinkWithQuietZone() {
        String link = "https://training.altenburger.io/#pair=K7F29QXM";
        int modules = QrCode.encodeText(link, QrCode.Ecc.MEDIUM).size;
        String svg = PairingQr.svg(link);
        assertThat(svg).startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + (modules + 8) + " " + (modules + 8) + "\"")
                .endsWith("</svg>")
                .contains("M4,4h1v1h-1z")              // top-left finder pattern starts inside the quiet zone
                .doesNotContain("K7F29QXM");
    }
}
