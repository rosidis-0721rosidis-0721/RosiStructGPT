package cn.ruilin.village;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ActorSafetyTest {
    @Test void guardMatchesOnlyUntrackedStaleActorsAtAnchor() {
        var p = Encounter.Profile.read("example:actor", Map.of("name","Example"));
        var a = new Encounter(UUID.randomUUID(),new Encounter.Point(20,64,-20),p);
        String token = ActorGuard.token(a.world,20,64,-20);
        var legacy = Set.of("rosistructgpt.duel");
        var stamped = Set.of("rosistructgpt.duel",token);
        assertTrue(ActorGuard.orphan(a,legacy,false,0,false,"HUSK","Example",true));
        assertTrue(ActorGuard.orphan(a,stamped,false,0,false,"HUSK","Example",false));
        assertFalse(ActorGuard.orphan(a,legacy,false,0,false,"HUSK","Other",true));
        assertFalse(ActorGuard.orphan(a,legacy,true,0,false,"HUSK","Example",true));
        assertFalse(ActorGuard.orphan(a,stamped,false,1,false,"HUSK","Example",true));
        assertFalse(ActorGuard.orphan(a,stamped,false,0,true,"HUSK","Example",true));
        assertFalse(ActorGuard.orphan(a,Set.of("rosistructgpt.duel","rosistructgpt.actor.other"),false,0,false,"HUSK","Example",true));
        assertFalse(ActorGuard.orphan(a,Set.of(),false,0,false,"HUSK","Example",true));
    }
    @Test void movementRequiresFullPathAndSupportWithinBounds() {
        assertTrue(ActorMotion.clear(.5,.5,.22,0,.35,.5,.5,8,(x,z)->true));
        assertFalse(ActorMotion.clear(.5,.5,.22,0,.35,.5,.5,8,(x,z)->x!=1));
        assertFalse(ActorMotion.clear(.5,.5,.22,0,.35,.5,.5,1,(x,z)->true));
        assertFalse(ActorMotion.clear(.5,.5,Double.NaN,0,.35,.5,.5,8,(x,z)->true));
    }
    @Test void optInAndNewShapes() {
        assertFalse(Encounter.Profile.read("test",Map.of()).rules().pursuit());
        var p=Encounter.Profile.read("test",Map.of("pursuit",true,"skills",List.of("OUTER","CENTER")));
        assertTrue(p.rules().pursuit());
        assertThrows(IllegalArgumentException.class,()->Encounter.Profile.read("test",Map.of("pursuit","true")));
        assertTrue(Rules.hits(Rules.Skill.OUTER,8,0,10));
        assertFalse(Rules.hits(Rules.Skill.OUTER,6,0,10));
        assertTrue(Rules.hits(Rules.Skill.CENTER,5,0,10));
        assertFalse(Rules.hits(Rules.Skill.CENTER,7,0,10));
    }
}
