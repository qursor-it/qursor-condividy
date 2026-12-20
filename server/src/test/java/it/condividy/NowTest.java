package it.condividy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Base64;
import org.junit.Test;
import static org.junit.Assert.*;

public class NowTest {
    @Test public void titleIsEscapedAndArtistDroppedWithoutTitle() {
        JsonObject o = JsonParser.parseString(LanServer.nowJson("Say \"hi\"\n</script>", "A & B")).getAsJsonObject();
        assertEquals("now", o.get("type").getAsString());
        assertEquals("Say \"hi\"\n</script>", o.get("title").getAsString());
        assertEquals("A & B", o.get("artist").getAsString());
        JsonObject none = JsonParser.parseString(LanServer.nowJson(null, "A")).getAsJsonObject();
        assertFalse(none.has("title") || none.has("artist"));
        assertTrue(JsonParser.parseString(LanServer.nowJson("x".repeat(500), null)).getAsJsonObject().get("title").getAsString().length() <= 120);
    }

    @Test public void coverRoundTripsAndOversizeIsDropped() {
        byte[] jpeg = {1, 2, 3, (byte) 255};
        assertArrayEquals(jpeg, Base64.getDecoder().decode(JsonParser.parseString(LanServer.coverJson(jpeg)).getAsJsonObject().get("data").getAsString()));
        assertFalse(JsonParser.parseString(LanServer.coverJson(new byte[150_001])).getAsJsonObject().has("data"));
        assertFalse(JsonParser.parseString(LanServer.coverJson(null)).getAsJsonObject().has("data"));
    }
}
