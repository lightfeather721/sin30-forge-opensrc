package client.sin30.gui.click;

import client.sin30.modules.Category;
import client.sin30.modules.impl.render.ClickGui;

import java.util.HashMap;
import java.util.Map;

/** Display-only translations for ClickGUI. Internal module and setting keys stay in English. */
final class ClickGuiLanguage {
    private static final Map<String, String> EXACT = new HashMap<>();

    static {
        // Categories and module names.
        put("Combat", "战斗"); put("Movement", "移动"); put("Player", "玩家");
        put("Render", "渲染"); put("Misc", "杂项"); put("Ghost", "幽灵"); put("World", "世界");
        put("AntiBots", "反机器人"); put("AntiKB", "反击退"); put("AutoSword", "自动切剑");
        put("AutoThrow", "自动投掷"); put("Backtrack", "回溯"); put("Criticals", "暴击");
        put("CrystalAura", "水晶光环"); put("FakeLag", "假延迟"); put("Displace", "位移");
        put("KillAura", "杀戮光环"); put("Disabler", "禁用器"); put("NameProtect", "名称保护");
        put("AimAssist", "瞄准辅助"); put("AutoClicker", "自动点击"); put("LegitTelly", "合法 Telly"); put("HWID Spoof", "硬件 ID 伪装");
        put("IQBoost", "智商增强"); put("SafeWalk", "安全行走"); 
        put("EntitySpeed", "实体加速"); put("FastWeb", "快速蛛网"); put("Fly", "飞行"); put("GuiMove", "界面移动");
        put("MovementFix", "移动修正"); put("NoDelay", "无延迟"); put("NoSlow", "无减速");
        put("Scaffold", "自动搭路"); put("Sprint", "疾跑"); put("ClickTP", "点击传送");
        put("ClickTP Support", "点击传送支持"); put("AutoMLG", "自动 MLG"); put("AutoWeb", "自动蜘蛛网");
        put("ChestStealer", "自动收箱"); put("GhostHand", "幽灵手"); put("Helper", "辅助");
        put("InvManager", "背包管理"); put("MidPearl", "中键珍珠"); put("NoFall", "防摔落");
        put("NoRotate", "无旋转"); put("ShiftDrag", "潜行拖拽"); put("Stuck", "卡位");
        put("BedESP", "床透视"); put("ChestESP", "箱子透视"); put("clickgui", "界面");
        put("FPSEdit", "帧率编辑"); put("Freecam", "自由视角"); put("FullBright", "满亮");
        put("GlowESP", "发光透视"); put("hud", "HUD"); put("NoAttackCooldown", "无攻击冷却");
        put("NoBlinded", "无失明效果"); put("NoCamClip", "相机穿墙"); put("NoFov", "无视野变化");
        put("NoHurtCam", "无受击镜头"); put("OldHitting", "旧版挥击"); put("Projectiles", "投射物");
        put("Orbit Particles", "环绕粒子"); put("Held radius", "环绕半径"); put("Attack radius", "攻击环绕半径");
        put("Trail length", "拖尾时长"); put("Attack duration", "攻击持续时间");
        put("ScoreBoard", "计分板"); put("TargetHUD", "目标 HUD"); put("AntiStaff", "反 staff");
        put("AutoTools", "自动工具"); put("AutoProtectBed", "自动护床"); put("BlockIn", "方块卡位");
        put("FastPlace", "快速放置"); put("GrimDisabler", "Grim 禁用器"); put("Nuker", "范围挖掘");
        put("Reconnect", "自动重连"); put("Teams", "队伍");
        put("Clutch", "救援放置"); put("Movement fix", "移动修正");
        put("Eagle", "边缘潜行"); put("Swing", "挥手");

        // Common controls and setting names. Unknown technical names remain visible.
        put("Language", "语言"); put("English", "英文"); put("中文", "中文"); put("Guest", "游客");
        put("Admin", "管理员"); put("Plus", "Plus"); put("Free", "Free"); put("Mode", "模式");
        put("Flat", "平面"); put("Third Person", "第三人称"); put("Enabled", "启用");
        put("Reset", "重置"); put("None", "无"); put("No modules", "没有模块");
        put("No matches", "没有匹配项"); put("Nothing matches", "没有匹配项");
        put("Search modules and settings", "搜索模块和设置"); put("Configs", "配置");
        put("No saved configs", "没有保存的配置"); put("Load", "加载"); put("Save", "保存");
        put("New config name", "新配置名称"); put("Invalid config", "配置无效");
        put("Failed to save config", "保存配置失败"); put("Failed to delete config", "删除配置失败");
        put("Failed to open", "打开失败"); put("Loaded", "已加载"); put("Saved", "已保存");
        put("Deleted", "已删除"); put("Target", "目标"); put("Targets", "目标"); put("Self", "自己");
        put("Enemy", "敌人"); put("Team", "队友"); put("Player", "玩家"); put("Players", "玩家");
        put("Invisible", "隐身"); put("Animals", "动物"); put("Mobs", "生物"); put("Items", "物品");
        put("Default", "默认"); put("Creative", "创造"); put("Camera", "相机");
        put("Button", "按键"); put("On", "开启"); put("Off", "关闭"); put("ON", "开启"); put("OFF", "关闭");
        put("Legit", "合法"); put("Normal", "普通"); put("Silent", "静默"); put("Visual", "视觉");
        put("Glow", "发光"); put("Outlined 2D", "二维轮廓"); put("Box", "方框");
        put("Color", "颜色"); put("Saturation", "饱和度"); put("Brightness", "亮度");
        put("Background", "背景"); put("Outline", "轮廓"); put("Names", "名称");
        put("Name details", "名称详情"); put("Name", "名称"); put("Equipment", "装备");
        put("Slots", "槽位"); put("Helmet", "头盔"); put("Chestplate", "胸甲");
        put("Leggings", "护腿"); put("Boots", "靴子"); put("Main hand", "主手");
        put("Health", "生命值"); put("Server rank", "服务器等级"); put("Ping", "延迟");
        put("Enabled", "启用"); put("Hide", "隐藏"); put("Keybind", "按键绑定");
        put("Edit HUD", "编辑 HUD"); put("Edit layout", "编辑布局"); put("Edit Slot", "编辑槽位");
        put("3D Screen", "三维屏幕"); put("3D Camera", "三维相机"); put("Screen Distance", "屏幕距离");
        put("Screen Yaw", "屏幕偏航"); put("Screen Pitch", "屏幕俯仰"); put("Screen Scale", "屏幕缩放");
        put("Camera Distance", "相机距离"); put("Camera Side", "相机横向位置"); put("Camera Height", "相机高度");
        put("Camera Pitch", "相机俯仰"); put("Mouse Parallax", "鼠标视差"); put("Mouse Yaw", "鼠标偏航");
        put("Mouse Pitch", "鼠标俯仰"); put("Mirror", "镜像"); put("Blocked First Person", "阻挡时第一人称");
        put("Avatar Yaw", "模型偏航"); put("Avatar Body", "模型身体"); put("Transition ms", "过渡毫秒数");
        put("Auto FOV Scale", "自动视野缩放");

        // High-frequency functional terms used by the module settings.
        put("Speed", "速度"); put("Strength", "强度"); put("Horizontal Speed", "水平速度"); put("Vertical Speed", "垂直速度");
        put("Range", "范围"); put("Aim Range", "瞄准范围"); put("Attack Range", "攻击范围");
        put("Distance", "距离"); put("Max Distance", "最大距离"); put("Min Distance", "最小距离");
        put("Radius", "半径"); put("Delay", "延迟"); put("Min Delay", "最小延迟"); put("Max Delay", "最大延迟");
        put("Switch Delay", "切换延迟"); put("Switch Size", "切换数量"); put("Priority", "优先级");
        put("Rotation", "旋转"); put("Rotation Mode", "旋转模式"); put("Rotation Speed", "旋转速度");
        put("Max Rotation Speed", "最大旋转速度"); put("Min Rotation Speed", "最小旋转速度");
        put("Prediction", "预测"); put("Prediction Ticks", "预测 Tick"); put("Attack Mode", "攻击模式");
        put("Attack Per Second", "每秒攻击次数"); put("Randomize APS", "随机化 APS"); put("Multi Attack", "多目标攻击");
        put("Ignore Invisible", "忽略隐身"); put("Ignore Teammates", "忽略队友"); put("Through Walls", "穿墙");
        put("Range Circle", "范围圆"); put("Range Circle Color", "范围圆颜色"); put("Range Circle Thickness", "范围圆线宽");
        put("Color", "颜色"); put("Text color", "文字颜色"); put("Opacity", "不透明度"); put("Scale", "缩放");
        put("Render", "渲染"); put("Render Body", "渲染身体"); put("Show Hand", "显示手臂"); put("Show Arrows", "显示箭头");
        put("Show Pearls", "显示珍珠"); put("Show Potions", "显示药水"); put("Show Eggs", "显示鸡蛋"); put("Show Snowballs", "显示雪球");
        put("Cancel On Damage", "受伤时取消"); put("Cancel On ClickTp", "传送时取消"); put("Cancel On Move", "移动时取消");
        put("Cancel On Liquid", "进入液体时取消"); put("Freeze Player", "冻结玩家"); put("Player Control", "玩家控制");
        put("Allow Interaction", "允许交互"); put("Interaction Mode", "交互模式"); put("Keep Sneaking", "保持潜行");
        put("Ignore Transparent Blocks", "忽略透明方块"); put("Ignore Openable Blocks", "忽略可打开方块");
        put("Ignore All Collision", "忽略所有碰撞"); put("Full Brightness", "完全亮度"); put("Show Submersion Fog", "显示水下雾");
        put("Auto Armor", "自动穿甲"); put("Smart Stealing", "智能收取"); put("Inventory Only", "仅背包");
        put("Silent Inventory", "静默背包"); put("No Jump Delay", "无跳跃延迟"); put("No swing", "不挥手");
        put("PlaceDelay", "放置延迟"); put("Break Block", "破坏方块"); put("Block Check", "方块检测");
        put("Void Check", "虚空检测"); put("Fall distance", "摔落距离"); put("Find Void", "寻找虚空");
        put("KeepSprint", "保持疾跑"); put("Movement Fix", "移动修正"); put("Movement Prediction", "移动预测");
        put("Target Strafe", "目标环绕"); put("Orbit", "环绕"); put("Through Walls", "穿墙");
        put("Logging", "日志记录"); put("Debug", "调试"); put("Trace Logger", "跟踪日志"); put("Observe Only", "仅观察");
        put("Allow Live Send", "允许实时发送"); put("Strict Provider Gate", "严格提供方校验"); put("Hosts", "主机");
    }

    private ClickGuiLanguage() { }

    private static void put(String source, String translated) { EXACT.put(source, translated); }

    static boolean chinese() {
        ClickGui module = ClickGui.INSTANCE;
        return module != null && "中文".equals(module.language.getValue());
    }

    static String text(String source) {
        if (source == null || !chinese()) return source;
        String exact = EXACT.get(source);
        if (exact != null) return exact;
        return translateWords(source);
    }

    static String category(Category category) {
        return category == null ? "" : text(category.displayName);
    }

    static String mode(String mode) {
        return text(mode == null ? "-" : mode);
    }

    private static String translateWords(String source) {
        String result = source;
        // Preserve technical names while translating recognizable English terms in compound labels.
        String[] terms = {"Enabled", "Distance", "Rotation", "Speed", "Attack", "Target", "Mode", "Delay",
                "Range", "Color", "Height", "Width", "Radius", "Scale", "Offset", "Ignore", "Show",
                "Enable", "Disable", "Check", "Random", "Min", "Max", "Player", "Entity", "Block",
                "World", "Item", "Air", "Ground", "Server", "Client", "Time", "Motion", "Movement",
                "Silent", "Auto", "Only", "On", "Off", "Bloom", "Compression", "Intensity", "Own", "Enemy",
                "Bed", "Beds", "Defense", "Tags", "Refresh", "FPS", "FOV", "FoV", "Full", "Bright", "Cooldown",
                "Hurt", "Cam", "Clip", "Projectiles", "Slot", "Slots", "Sword", "Pickaxe", "Axe", "Blocks",
                "Food", "Pearl", "Water", "Bucket", "Cobweb", "Golden", "Apple", "Chest", "Ender", "Furnace",
                "BrewingStand", "Lava", "Eggs", "Snowballs", "Rod", "Count", "Size", "Place", "Break", "Fall",
                "ClickTp", "Jitter", "Randomization", "Yaw", "Pitch", "Turn", "Smooth", "View", "Body",
                "Interaction", "Navigation", "Submersion", "Fog", "Transparent", "Openable", "Collision", "Initial",
                "Perspective", "Always", "Remote", "Live", "Send", "Strict", "Provider", "Gate", "Trace", "Logger",
                "Observe", "Allow", "Scaffolding", "Throw", "Throwing", "Swing", "Jump", "Slow", "Fast", "Place",
                "Back", "Forward", "Switch", "Size", "Prefer", "Baby", "More", "Particles", "Name", "Names",
                "Equipment", "Health", "Ping", "Rank", "Text", "Background", "Outline", "Original", "World",
                "Replace", "Button", "Click", "Pulse", "Predict", "Legal", "Legit", "GroundMode", "AirMode"};
        String[] values = {"启用", "距离", "旋转", "速度", "攻击", "目标", "模式", "延迟", "范围", "颜色",
                "高度", "宽度", "半径", "缩放", "偏移", "忽略", "显示", "启用", "禁用", "检测", "随机",
                "最小", "最大", "玩家", "实体", "方块", "世界", "物品", "空中", "地面", "服务器", "客户端",
                "时间", "运动", "移动", "静默", "自动", "仅", "开启", "关闭", "光晕", "压缩", "强度", "自身", "敌方",
                "床", "床", "防御", "标签", "刷新", "帧率", "视野", "视野", "完全", "亮度", "冷却",
                "受伤", "相机", "穿透", "投射物", "槽位", "槽位", "剑", "镐", "斧", "方块", "食物", "珍珠",
                "水", "桶", "蜘蛛网", "金", "苹果", "箱子", "末影", "熔炉", "酿造台", "岩浆", "鸡蛋", "雪球",
                "鱼竿", "数量", "大小", "放置", "破坏", "摔落", "传送", "抖动", "随机化", "偏航", "俯仰", "转向",
                "平滑", "视角", "身体", "交互", "导航", "浸水", "雾", "透明", "可打开", "碰撞", "初始", "视角",
                "始终", "远程", "实时", "发送", "严格", "提供方", "校验", "跟踪", "日志", "观察", "允许", "搭路",
                "投掷", "投掷", "挥手", "跳跃", "减速", "快速", "放置", "返回", "前进", "切换", "数量", "偏好",
                "幼年", "更多", "粒子", "名称", "名称", "装备", "生命值", "延迟", "等级", "文字", "背景", "轮廓",
                "原版", "世界", "替换", "按键", "点击", "脉冲", "预测", "合法", "合法", "地面模式", "空中模式"};
        for (int i = 0; i < terms.length; i++) {
            result = result.replaceAll("(?i)(?<![A-Za-z])" + java.util.regex.Pattern.quote(terms[i]) + "(?![A-Za-z])", values[i]);
        }
        return result;
    }
}
