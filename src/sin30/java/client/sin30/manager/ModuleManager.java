package client.sin30.manager;

import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.modules.impl.render.*;
import client.sin30.modules.impl.combat.*;
import client.sin30.modules.impl.movement.*;
import client.sin30.modules.impl.misc.*;
import client.sin30.modules.impl.ghost.NameProtect;
import client.sin30.modules.impl.world.*;
import client.sin30.modules.impl.player.*;
import client.sin30.modules.impl.exploit.Disabler;
import client.sin30.modules.impl.ghost.LegitTelly;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ModuleManager {
    private final List<Module> modules = new ArrayList<>();
    public void initModules() {
        if (!modules.isEmpty()) return;
        register(new ClickGui());
        register(new GlowESP());
        register(new ChestESP());
        register(new BedESP());
        register(new Hud());
        register(new TargetHUD());
        register(new Projectiles());
        register(new OrbitParticles());
        register(new FPSEdit());
        register(new FreeCam());
        register(new FullBright());
        register(new NoAttackCooldown());
        register(new NoBlinded());
        register(new NoCamClip());
        register(new NoFov());
        register(new NoHurtCam());
        register(new OldHitting());
        register(new GuiMove());
        register(new MovementFix());
        register(new NoDelay());
        register(new Sprint());
        register(new AimAssist());
        register(new AutoClicker());
        register(new IQBoost());
        register(new HwidSpoof());
        register(new SafeWalk());
        register(new NameProtect());
        register(new FastPlace());
        register(new GrimDisabler());
        register(new Disabler());
        register(new AntiBots());
        register(new AntiKB());
        register(new AutoSword());
        register(new AutoThrow());
        register(new Backtrack());
        register(new Criticals());
        register(new CrystalAura());
        register(new Displace());
        register(new FakeLag());
        register(new KillAura());
        register(new EntitySpeed());
        register(new FastWeb());
        register(new ClickTp());
        register(new Fly());
        register(new NoSlow());
        register(new Scaffold());
        register(new AutoMLG());
        register(new AutoWeb());
        register(new ChestStealer());
        register(new GhostHand());
        register(new Helper());
        register(new InvManager());
        register(new MidPearl());
        register(new NoFall());
        register(new NoRotate());
        register(new ShiftDrag());
        register(new Stuck());
        register(new ScoreBoard());
        register(new AntiStaff());
        register(new AutoTools());
        register(new BlockIn());
        register(new Nuker());
        register(new Reconnect());
        register(new Teams());
        register(new AutoProtectBed());
        register(new PacketBreak());
        register(new LegitTelly());
    }
    /** Apply source defaults after the client event bus exists, before saved settings. */
    public void enableDefaults() {
        getModule(Hud.class).setEnabled(true);
        getModule(MovementFix.class).setEnabled(true);
        getModule(Sprint.class).setEnabled(true);
        getModule(HwidSpoof.class).setEnabled(true);
    }
    public void register(Module m) {
        if (modules.stream().anyMatch(other -> other.getName().equalsIgnoreCase(m.getName()))) throw new IllegalStateException("Duplicate: " + m.getName());
        m.registerSettings(); modules.add(m);
    }
    public List<Module> getModules() { return List.copyOf(modules); }
    public List<Module> getModulesByCategory(Category c) {
        return modules.stream().filter(m -> m.getCategory() == c && !m.isHidden()).sorted(Comparator.comparing(Module::getName)).toList();
    }
    public Module getModule(String name) {
        return modules.stream().filter(m -> m.getName().replace(" ", "").equalsIgnoreCase(name.replace(" ", ""))).findFirst().orElseThrow();
    }
    public <T extends Module> T getModule(Class<T> type) { return modules.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow(); }
}



