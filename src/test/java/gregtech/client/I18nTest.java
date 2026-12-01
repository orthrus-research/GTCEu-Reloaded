package gregtech.client;

import gregtech.Bootstrap;

import net.minecraft.client.resources.I18n;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class I18nTest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    public void testI18n() {
        assertEquals("sus", I18n.format("sus"));
        assertEquals("sus", I18n.format("sus", "Sus"));
    }
}
