package gregtech.client.renderer.look;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** The format's samples, copied with their verdicts and the table of turns. */
final class MultimeshSamples {

    static final String FOLDER = "/gregtech/multimeshes/";

    private MultimeshSamples() {}

    static byte[] bytes(String file) {
        try (InputStream stream = MultimeshSamples.class.getResourceAsStream(FOLDER + file)) {
            if (stream == null) throw new AssertionError("no sample " + file);
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JsonObject json(String file) {
        JsonElement read = JsonParser.parseReader(
                new InputStreamReader(new ByteArrayInputStream(bytes(file)), StandardCharsets.UTF_8));
        return read.getAsJsonObject();
    }

    static JsonArray verdicts(String which) {
        return json("verdicts.json").getAsJsonArray(which);
    }
}
