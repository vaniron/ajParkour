package us.ajg0702.parkour.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import us.ajg0702.parkour.AjParkourPlugin;
import us.ajg0702.parkour.config.Messages;
import us.ajg0702.parkour.game.Area;
import us.ajg0702.parkour.game.Difficulty;
import us.ajg0702.parkour.game.GameManager.StartResult;
import us.ajg0702.parkour.game.JumpGenerator.Bounds;
import us.ajg0702.parkour.game.Loc;
import us.ajg0702.parkour.game.Portal;
import us.ajg0702.parkour.game.Session;
import us.ajg0702.parkour.stats.BoardEntry;
import us.ajg0702.parkour.stats.Period;
import us.ajg0702.parkour.stats.StatsService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The /ajparkour command and its tab completion. */
public final class ParkourCommand implements CommandExecutor, TabCompleter {

    /** Area names that would collide with leaderboard names. */
    private static final List<String> RESERVED_AREA_NAMES = List.of("overall", "daily", "weekly", "monthly");
    private static final int RECOMMENDED_AREA_SIZE = 20;

    /** An area that is being created or edited; only one at a time, as before. */
    private static final class Draft {
        String name;
        Loc pos1, pos2, fallPos;
        Difficulty difficulty;
        Integer max;
    }

    private final AjParkourPlugin plugin;
    private Draft draft;
    private UUID draftOverrideAsked;

    public ParkourCommand(AjParkourPlugin plugin) {
        this.plugin = plugin;
    }

    private Messages msgs() {
        return plugin.messages();
    }

    private String msg(String key, CommandSender sender) {
        return msgs().get(key, sender instanceof Player p ? p : null);
    }

    private boolean deny(CommandSender sender) {
        sender.sendMessage(msg("noperm", sender));
        return true;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(mainHelp(sender, label));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "start" -> start(sender, label, args);
            case "top" -> top(sender, args);
            case "list" -> list(sender);
            case "areas" -> listAreas(sender);
            case "blocks" -> blocks(sender, args);
            case "reset" -> reset(sender, label, args);
            case "version" -> sender.sendMessage(Messages.color("&aajParkour &2v&a" + plugin.getDescription().getVersion()
                    + " &2by &6ajgeiss0702&2, rewritten for Pokeland"));
            case "removearea" -> removeArea(sender, args);
            case "edit" -> edit(sender, label, args);
            case "portals" -> portals(sender, label, args);
            case "setup" -> setup(sender, label, args);
            case "reload" -> reload(sender, label, args);
            default -> sender.sendMessage(mainHelp(sender, label));
        }
        return true;
    }

    // ----- playing -----

    private void start(CommandSender sender, String label, String[] args) {
        if (plugin.areas().areas().isEmpty()) {
            String detail = sender.hasPermission("ajparkour.setup")
                    ? msg("errors.notsetup.admin", sender).replace("{CMD}", label)
                    : msg("errors.notsetup.player", sender);
            sender.sendMessage(msg("errors.notsetup.base", sender) + "\n" + detail);
            return;
        }
        Player self = sender instanceof Player p ? p : null;

        Player target;
        Area area = null;
        if (args.length == 1) {
            target = self;
        } else if (args.length == 2) {
            Player other = Bukkit.getPlayerExact(args[1]);
            if (other != null) {
                if (!sender.hasPermission("ajparkour.start.others")) {
                    deny(sender);
                    return;
                }
                target = other;
            } else {
                area = plugin.areas().area(args[1]);
                if (self != null && !sender.hasPermission("ajparkour.start.area")) {
                    deny(sender);
                    return;
                }
                if (self != null && area == null) {
                    sender.sendMessage(msg("start.no-area-player", sender).replace("{INPUT}", args[1]));
                    return;
                }
                target = self;
            }
        } else {
            boolean allowed = sender.hasPermission("ajparkour.start.othersarea")
                    || (sender.hasPermission("ajparkour.start.others") && sender.hasPermission("ajparkour.start.area"));
            if (!allowed) {
                deny(sender);
                return;
            }
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(msg("start.unknown-player", sender));
                return;
            }
            area = plugin.areas().area(args[2]);
            if (area == null) {
                sender.sendMessage(msg("start.unknown-area", sender));
                return;
            }
        }

        if (target == null) {
            sender.sendMessage(msg("not-from-console", sender));
            return;
        }
        if (target == self && plugin.settings().startDisabledWorlds().contains(self.getWorld().getName())) {
            sender.sendMessage(msg("disabledworld", sender));
            return;
        }

        StartResult result = plugin.games().start(target, area);
        if (result == StartResult.ALREADY_IN && target == self) {
            sender.sendMessage(msg("alreadyin", sender));
        }
        if (result == StartResult.STARTED && target != self) {
            String key = area == null ? "start.started-other" : "start.started-other-area";
            sender.sendMessage(msg(key, sender).replace("{PLY}", target.getName())
                    .replace("{AREA}", area == null ? "" : area.name()));
        }
    }

    private void top(CommandSender sender, String[] args) {
        StatsService stats = plugin.stats();
        String arg = args.length > 1 ? args[1] : null;
        Period period = arg == null ? null : Period.fromKey(arg);

        List<BoardEntry> board;
        String header;
        if (period != null) {
            board = stats.periodTop(period);
            header = msg("top.header-period", sender).replace("{PERIOD}", msgs().get("periods." + period.key()));
        } else if (arg != null) {
            board = stats.top(arg);
            header = msg("top.header-area", sender).replace("{AREA}", arg);
        } else {
            board = stats.top(null);
            header = msg("top.header", sender);
        }
        if (board.isEmpty()) {
            sender.sendMessage(msg("nobodys-played-yet", sender));
            return;
        }

        StringBuilder out = new StringBuilder(header);
        String format = msgs().get("top.format");
        int shown = Math.min(board.size(), plugin.settings().topShown());
        for (int i = 0; i < shown; i++) {
            BoardEntry entry = board.get(i);
            out.append('\n').append(format
                    .replace("{#}", Integer.toString(i + 1))
                    .replace("{NAME}", entry.name())
                    .replace("{SCORE}", Integer.toString(entry.score()))
                    .replace("{TIME}", msgs().time(entry.time())));
        }
        sender.sendMessage(out.toString());
    }

    private void list(CommandSender sender) {
        StringBuilder out = new StringBuilder(msg("list.header", sender));
        if (plugin.games().sessions().isEmpty()) {
            out.append('\n').append(msgs().get("list.none"));
        }
        for (Session s : plugin.games().sessions()) {
            out.append('\n').append(msgs().get("list.format")
                    .replace("{NAME}", s.getPlayer().getName())
                    .replace("{SCORE}", Integer.toString(s.getScore())));
        }
        sender.sendMessage(out.toString());
    }

    private void blocks(CommandSender sender, String[] args) {
        if (args.length > 1) {
            if (!sender.hasPermission("ajparkour.selector.openothers")) {
                deny(sender);
                return;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(msg("couldnt-find-player", sender).replace("{PLAYER}", args[1]));
                return;
            }
            plugin.selector().open(target);
            sender.sendMessage(msg("blockselector.openedfor", sender).replace("{PLAYER}", target.getName()));
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("not-from-console", sender));
            return;
        }
        if (!sender.hasPermission("ajparkour.selector")) {
            deny(sender);
            return;
        }
        plugin.selector().open(player);
    }

    // ----- administration -----

    private void reset(CommandSender sender, String label, String[] args) {
        if (sender instanceof Player && !sender.hasPermission("ajparkour.reset")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg("reset.usage", sender).replace("{CMD}", label));
            return;
        }
        UUID id = plugin.stats().findByName(args[1]);
        if (id == null || !plugin.stats().resetPlayer(id)) {
            sender.sendMessage(msg("couldnt-find-player", sender).replace("{PLAYER}", args[1]));
            return;
        }
        sender.sendMessage(msg("reset.success", sender).replace("{PLAYER}", args[1]));
    }

    private void listAreas(CommandSender sender) {
        StringBuilder out = new StringBuilder(msg("commands.listareas.header", sender));
        if (plugin.areas().areas().isEmpty()) {
            out.append('\n').append(msg("commands.listareas.none", sender));
        }
        for (Area area : plugin.areas().areas()) {
            out.append('\n').append(msgs().get("commands.listareas.format")
                    .replace("{NAME}", area.name())
                    .replace("{DIFFICULTY}", area.difficulty().name()));
        }
        sender.sendMessage(out.toString());
    }

    private void removeArea(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ajparkour.setup")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg("areas.remove.help", sender));
            return;
        }
        Area area = plugin.areas().area(args[1]);
        if (area == null) {
            sender.sendMessage(msg("areas.remove.cannot-find", sender));
            return;
        }
        // Games in the area would otherwise keep running in a box nobody manages any more.
        for (Session s : List.copyOf(plugin.games().sessions())) {
            if (s.getArea().name().equals(area.name())) plugin.games().kick(s.getPlayer());
        }
        plugin.areas().removeArea(area.name());
        sender.sendMessage(msg("areas.remove.success", sender).replace("{NAME}", area.name()));
    }

    private void reload(CommandSender sender, String label, String[] args) {
        if (!sender.hasPermission("ajparkour.reload")) {
            deny(sender);
            return;
        }
        List<String> files = AjParkourPlugin.RELOADABLE;
        if (args.length < 2) {
            sender.sendMessage(msg("reload.usage", sender).replace("{CMD}", label)
                    .replace("{POSS}", String.join(", ", files) + ", all"));
            return;
        }
        String what = args[1].toLowerCase(Locale.ROOT);
        for (String file : what.equals("all") ? files : List.of(what)) {
            if (plugin.reload(file)) {
                sender.sendMessage(Messages.color("&aReloaded " + file + "!"));
            } else {
                sender.sendMessage(Messages.color("&cCould not find file for " + file + "!"));
            }
        }
    }

    private void portals(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("not-from-console", sender));
            return;
        }
        if (!sender.hasPermission("ajparkour.setup") && !sender.hasPermission("ajparkour.portals")) {
            deny(sender);
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "list" -> {
                StringBuilder out = new StringBuilder(msg("portals.list.header", sender));
                for (Portal portal : plugin.areas().portals()) {
                    String key = portal.area() == null ? "portals.list.format.no-area" : "portals.list.format.area";
                    out.append('\n').append(msgs().get(key)
                            .replace("{NAME}", portal.name())
                            .replace("{COORDS}", portal.loc().coords())
                            .replace("{AREA}", portal.area() == null ? "" : portal.area()));
                }
                sender.sendMessage(out.toString());
            }
            case "create" -> {
                if (args.length < 3) {
                    sender.sendMessage(msg("portals.create.help", sender).replace("{CMD}", label));
                    return;
                }
                Area area = args.length >= 4 ? plugin.areas().area(args[3]) : null;
                if (args.length >= 4 && area == null) {
                    sender.sendMessage(msg("start.unknown-area", sender));
                    return;
                }
                plugin.areas().savePortal(new Portal(args[2], Loc.of(player.getLocation()), area == null ? null : area.name()));
                sender.sendMessage(msg("portals.create.success", sender).replace("{NAME}", args[2]));
            }
            case "remove" -> {
                if (args.length < 3) {
                    sender.sendMessage(msg("portals.remove.help", sender));
                    return;
                }
                if (plugin.areas().removePortal(args[2])) {
                    sender.sendMessage(msg("portals.remove.success", sender).replace("{NAME}", args[2]));
                } else {
                    sender.sendMessage(msg("portals.remove.cannot-find", sender));
                }
            }
            default -> sender.sendMessage(String.join("\n",
                    msg("commands.portals.header", sender),
                    msg("commands.portals.list", sender),
                    msg("commands.portals.create", sender),
                    msg("commands.portals.remove", sender)).replace("{CMD}", label));
        }
    }

    /** Starts a draft, asking for the command to be repeated when another draft would be discarded. */
    private boolean beginDraft(Player player) {
        if (draft != null && !player.getUniqueId().equals(draftOverrideAsked)) {
            player.sendMessage(msg("setup.already-creating", player));
            draftOverrideAsked = player.getUniqueId();
            return false;
        }
        draft = new Draft();
        draftOverrideAsked = null;
        return true;
    }

    private void edit(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("not-from-console", sender));
            return;
        }
        if (!sender.hasPermission("ajparkour.setup")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(msg("setup.edit.no-name", sender));
            return;
        }
        Area area = plugin.areas().area(args[1]);
        if (area == null) {
            sender.sendMessage(msg("setup.edit.no-area", sender));
            return;
        }
        if (!beginDraft(player)) return;
        draft.name = area.name();
        draft.pos1 = area.pos1();
        draft.pos2 = area.pos2();
        draft.fallPos = area.fallPos();
        draft.difficulty = area.difficulty();
        draft.max = area.rawMaxPlayers();
        sender.sendMessage(msg("setup.edit.loaded", sender).replace("{CMD}", label));
    }

    private void setup(CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("not-from-console", sender));
            return;
        }
        if (!sender.hasPermission("ajparkour.setup")) {
            deny(sender);
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";

        if (action.equals("create")) {
            if (args.length < 3) {
                sender.sendMessage(msg("setup.no-name", sender));
                return;
            }
            if (RESERVED_AREA_NAMES.contains(args[2].toLowerCase(Locale.ROOT))) {
                sender.sendMessage(msg("setup.invalid-name", sender));
                return;
            }
            if (!beginDraft(player)) return;
            draft.name = args[2];
            sender.sendMessage(msg("setup.created", sender));
            return;
        }

        List<String> actions = List.of("pos1", "pos2", "fallpos", "difficulty", "we", "max", "save", "info");
        if (!actions.contains(action)) {
            sender.sendMessage(setupHelp(sender, label));
            return;
        }
        if (draft == null) {
            sender.sendMessage(msg("setup.need-to-create", sender));
            return;
        }

        switch (action) {
            case "pos1" -> {
                draft.pos1 = Loc.of(player.getLocation());
                sender.sendMessage(msg("setup.set.pos1", sender));
                warnIfSmall(player);
            }
            case "pos2" -> {
                draft.pos2 = Loc.of(player.getLocation());
                sender.sendMessage(msg("setup.set.pos2", sender));
                warnIfSmall(player);
            }
            case "fallpos" -> {
                draft.fallPos = Loc.of(player.getLocation());
                sender.sendMessage(msg("setup.set.fallpos", sender));
            }
            case "difficulty" -> {
                if (args.length < 3) {
                    sender.sendMessage(msg("setup.diff.need-args", sender));
                    return;
                }
                Difficulty difficulty = Difficulty.parse(args[2]);
                if (difficulty == null) {
                    sender.sendMessage(msg("setup.diff.not-valid", sender));
                    return;
                }
                draft.difficulty = difficulty;
                sender.sendMessage(msg("setup.set.diff", sender));
            }
            case "we" -> {
                if (Bukkit.getPluginManager().getPlugin("WorldEdit") == null) {
                    sender.sendMessage(msg("setup.we.not-installed", sender));
                    return;
                }
                Loc[] corners = WorldEditHook.selection(player);
                if (corners == null) {
                    sender.sendMessage(msg("setup.we.incomplete-selection", sender));
                    return;
                }
                draft.pos1 = corners[0];
                draft.pos2 = corners[1];
                sender.sendMessage(msg("setup.set.we", sender));
                warnIfSmall(player);
            }
            case "max" -> {
                if (args.length < 3) {
                    sender.sendMessage(msg("setup.max.need-args", sender));
                    return;
                }
                try {
                    draft.max = Integer.parseInt(args[2]);
                } catch (NumberFormatException e) {
                    sender.sendMessage(msg("numberformatexception", sender));
                    return;
                }
                sender.sendMessage(msg("setup.set.max", sender));
            }
            case "save" -> {
                boolean complete = draft.pos1 != null && draft.pos2 != null && draft.difficulty != null
                        && draft.pos1.world().equals(draft.pos2.world());
                if (!complete) {
                    sender.sendMessage(msg("setup.save.not-done", sender).replace("{CMD}", label));
                    return;
                }
                Area area = new Area(draft.name, draft.pos1, draft.pos2, draft.fallPos, draft.difficulty,
                        draft.max == null ? -1 : draft.max);
                plugin.areas().saveArea(area);
                draft = null;
                draftOverrideAsked = null;
                sender.sendMessage(msg("setup.save.success", sender).replace("{NAME}", area.name()));
            }
            default -> sender.sendMessage(String.join("\n",
                    msg("setup.info.header", sender),
                    Messages.color((draft.pos1 != null ? "&a" : "&c") + "pos1"),
                    Messages.color((draft.pos2 != null ? "&a" : "&c") + "pos2"),
                    Messages.color((draft.difficulty != null ? "&a" : "&c") + "difficulty"),
                    Messages.color((draft.max != null ? "&a" : "&7") + "max"),
                    Messages.color((draft.fallPos != null ? "&a" : "&7") + "fallpos")));
        }
    }

    private void warnIfSmall(Player player) {
        if (draft.pos1 == null || draft.pos2 == null) return;
        Bounds b = Bounds.of(draft.pos1.blockX(), draft.pos1.blockY(), draft.pos1.blockZ(),
                draft.pos2.blockX(), draft.pos2.blockY(), draft.pos2.blockZ());
        int l = b.maxX() - b.minX(), h = b.maxY() - b.minY(), w = b.maxZ() - b.minZ();
        if (l < RECOMMENDED_AREA_SIZE || h < RECOMMENDED_AREA_SIZE || w < RECOMMENDED_AREA_SIZE) {
            player.sendMessage(msg("setup.area.too-small", player)
                    .replace("{l}", Integer.toString(l))
                    .replace("{w}", Integer.toString(w))
                    .replace("{h}", Integer.toString(h)));
        }
    }

    // ----- help -----

    private String mainHelp(CommandSender sender, String label) {
        List<String> lines = new ArrayList<>();
        lines.add(msg("commands.help.header", sender));
        lines.add(msg("commands.help.start", sender));
        if (sender.hasPermission("ajparkour.start.area")) lines.add(msg("commands.help.startarea", sender));
        if (sender.hasPermission("ajparkour.start.others")) lines.add(msg("commands.help.startothers", sender));
        lines.add(msg("commands.help.top", sender));
        lines.add(msg("commands.help.list", sender));
        lines.add(msg("commands.help.areas", sender));
        if (sender.hasPermission("ajparkour.setup")) {
            lines.add(msg("commands.help.setup", sender));
            lines.add(msg("commands.help.portals", sender));
        }
        return String.join("\n", lines).replace("{CMD}", label);
    }

    private String setupHelp(CommandSender sender, String label) {
        List<String> lines = new ArrayList<>();
        lines.add(msg("commands.setup.header", sender));
        for (String key : List.of("create", "pos1", "pos2", "we", "fallpos", "diff", "max", "info", "save", "edit")) {
            lines.add(msg("commands.setup." + key, sender));
        }
        return String.join("\n", lines).replace("{CMD}", label);
    }

    // ----- tab completion -----

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        boolean setup = sender.hasPermission("ajparkour.setup");
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("start", "top", "list", "areas", "version"));
            if (sender.hasPermission("ajparkour.selector")) options.add("blocks");
            if (sender.hasPermission("ajparkour.reload")) options.add("reload");
            if (sender.hasPermission("ajparkour.reset")) options.add("reset");
            if (setup) options.addAll(List.of("setup", "edit", "removearea"));
            if (setup || sender.hasPermission("ajparkour.portals")) options.add("portals");
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "top" -> {
                    for (Period period : Period.values()) options.add(period.key());
                    options.addAll(areaNames());
                }
                case "start" -> {
                    if (sender.hasPermission("ajparkour.start.area")) options.addAll(areaNames());
                    if (sender.hasPermission("ajparkour.start.others")) return null; // player names
                }
                case "edit", "removearea" -> {
                    if (setup) options.addAll(areaNames());
                }
                case "reload" -> {
                    options.addAll(AjParkourPlugin.RELOADABLE);
                    options.add("all");
                }
                case "setup" -> {
                    if (setup) options.addAll(List.of("create", "pos1", "pos2", "we", "fallpos", "difficulty", "max", "info", "save"));
                }
                case "portals" -> options.addAll(List.of("list", "create", "remove"));
                case "blocks", "reset" -> {
                    return null;
                }
                default -> {
                }
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("setup") && args[1].equalsIgnoreCase("difficulty")) {
                for (Difficulty d : Difficulty.values()) options.add(d.key());
            } else if (args[0].equalsIgnoreCase("start")) {
                options.addAll(areaNames());
            } else if (args[0].equalsIgnoreCase("portals") && args[1].equalsIgnoreCase("remove")) {
                plugin.areas().portals().forEach(portal -> options.add(portal.name()));
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("portals") && args[1].equalsIgnoreCase("create")) {
            options.addAll(areaNames());
        }

        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }

    private List<String> areaNames() {
        List<String> names = new ArrayList<>();
        plugin.areas().areas().forEach(area -> names.add(area.name()));
        return names;
    }
}
