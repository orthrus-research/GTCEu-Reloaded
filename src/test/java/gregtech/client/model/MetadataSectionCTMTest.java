package gregtech.client.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gregtech.client.model.customtexture.MetadataSectionCTM;
import org.junit.jupiter.api.Test;

public class MetadataSectionCTMTest {

    private static MetadataSectionCTM parse(String json) {
        JsonObject object = new JsonParser().parse(json).getAsJsonObject();
        return MetadataSectionCTM.fromJson(object);
    }

    @Test
    public void lightObjectSetsBlockAndSkyLightSeparately() {
        MetadataSectionCTM meta = parse("{\"gregtech\":true,\"extra\":{\"light\":{\"block\":15,\"sky\":3}}}");
        assertEquals(15, meta.blockLight);
        assertEquals(3, meta.skyLight);
    }

    @Test
    public void lightNumberSetsBoth() {
        MetadataSectionCTM meta = parse("{\"gregtech\":true,\"extra\":{\"light\":7}}");
        assertEquals(7, meta.blockLight);
        assertEquals(7, meta.skyLight);
    }
}
