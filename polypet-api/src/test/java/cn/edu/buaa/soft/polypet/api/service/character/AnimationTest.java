package cn.edu.buaa.soft.polypet.api.service.character;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class AnimationTest {

    @Test
    void rejectsAnimationWithoutFrames() {
        assertThrows(IllegalArgumentException.class, () -> new Animation(List.of(), List.of(), true));
    }

    @Test
    void rejectsNullFrameLists() {
        assertThrows(NullPointerException.class, () -> new Animation(null, List.of(), true));
        assertThrows(NullPointerException.class, () -> new Animation(List.of(), null, false));
    }
}
