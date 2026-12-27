package cn.edu.buaa.soft.polypet.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.buaa.soft.polypet.api.service.app.AppService;
import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;
import cn.edu.buaa.soft.polypet.api.service.input.InputSource;
import cn.edu.buaa.soft.polypet.api.service.loader.LoaderService;
import cn.edu.buaa.soft.polypet.api.service.pet.Pet;
import cn.edu.buaa.soft.polypet.api.service.tray.TrayMenu;
import org.junit.jupiter.api.Test;

/** 服务名是插件清单引用的公开约定，不能随意改动；事件名以所属服务名为前缀。 */
class ServiceDefinitionsTest {

    @Test
    void serviceNamesMatchArchitectureTable() {
        assertEquals("input", InputSource.KEY.name());
        assertEquals("pet", Pet.KEY.name());
        assertEquals("character", CharacterPack.KEY.name());
        assertEquals("character-shi-xiao-xin", CharacterPack.keyOf("shi-xiao-xin").name());
        assertEquals("tray", TrayMenu.KEY.name());
        assertEquals("loader", LoaderService.KEY.name());
        assertEquals("app", AppService.KEY.name());
    }

    @Test
    void characterServicesRejectNamesThatManifestsCannotDeclare() {
        assertThrows(NullPointerException.class, () -> CharacterPack.keyOf(null));
        assertThrows(IllegalArgumentException.class, () -> CharacterPack.keyOf("士小信"));
    }

    @Test
    void eventNamesArePrefixedWithTheirServiceName() {
        assertPrefixed(InputSource.KEY.name(), InputSource.TAP.name());
        assertPrefixed(InputSource.KEY.name(), InputSource.RELEASE.name());
        assertPrefixed(InputSource.KEY.name(), InputSource.FILTER.name());
        assertPrefixed(Pet.KEY.name(), Pet.CLICK.name());
        assertPrefixed(LoaderService.KEY.name(), LoaderService.CHANGED.name());
    }

    private static void assertPrefixed(String service, String event) {
        assertTrue(event.startsWith(service + "/"), event + " 应以 " + service + "/ 开头");
    }
}
