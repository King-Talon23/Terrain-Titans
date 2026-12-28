package com.kingtalon23.titans.core;

import com.kingtalon23.titans.body.ArchWalker;
import com.kingtalon23.titans.body.BearBody;
import com.kingtalon23.titans.body.BighornBody;
import com.kingtalon23.titans.body.BipedalWalker;
import com.kingtalon23.titans.body.CrawlerBody;
import com.kingtalon23.titans.body.FlyingBody;
import com.kingtalon23.titans.body.KinematicRig.Bone;
import com.kingtalon23.titans.body.KrakenBody;
import com.kingtalon23.titans.body.LynxBody;
import com.kingtalon23.titans.body.MammothWalker;
import com.kingtalon23.titans.body.MantisBody;
import com.kingtalon23.titans.body.RedwoodWalker;
import com.kingtalon23.titans.body.RexWalker;
import com.kingtalon23.titans.body.SandwichBody;
import com.kingtalon23.titans.body.ScuttlerBody;
import com.kingtalon23.titans.body.SerpentBody;
import com.kingtalon23.titans.body.SwimmerBody;
import com.kingtalon23.titans.body.TitanBody;
import com.kingtalon23.titans.body.ToadBody;
import com.kingtalon23.titans.body.TortoiseWalker;
import com.kingtalon23.titans.body.TurtleBody;
import com.kingtalon23.titans.body.WhaleBody;
import com.kingtalon23.titans.body.WormBody;
import com.kingtalon23.titans.shape.AnglerShape;
import com.kingtalon23.titans.shape.ArchShape;
import com.kingtalon23.titans.shape.BatShape;
import com.kingtalon23.titans.shape.BearShape;
import com.kingtalon23.titans.shape.BighornShape;
import com.kingtalon23.titans.shape.CentipedeShape;
import com.kingtalon23.titans.shape.CrabShape;
import com.kingtalon23.titans.shape.DragonShape;
import com.kingtalon23.titans.shape.GolemShape;
import com.kingtalon23.titans.shape.KrakenShape;
import com.kingtalon23.titans.shape.LionfishShape;
import com.kingtalon23.titans.shape.LynxShape;
import com.kingtalon23.titans.shape.MammothShape;
import com.kingtalon23.titans.shape.MantisShape;
import com.kingtalon23.titans.shape.MothShape;
import com.kingtalon23.titans.shape.OwlShape;
import com.kingtalon23.titans.shape.RayShape;
import com.kingtalon23.titans.shape.RedwoodShape;
import com.kingtalon23.titans.shape.RexShape;
import com.kingtalon23.titans.shape.SandwichShape;
import com.kingtalon23.titans.shape.SealShape;
import com.kingtalon23.titans.shape.SkyrayShape;
import com.kingtalon23.titans.shape.SlothShape;
import com.kingtalon23.titans.shape.SnakeShape;
import com.kingtalon23.titans.shape.SpiderShape;
import com.kingtalon23.titans.shape.StagShape;
import com.kingtalon23.titans.shape.TitanShape;
import com.kingtalon23.titans.shape.TitanSkin;
import com.kingtalon23.titans.shape.ToadShape;
import com.kingtalon23.titans.shape.TortoiseShape;
import com.kingtalon23.titans.shape.TurtleShape;
import com.kingtalon23.titans.shape.VultureShape;
import com.kingtalon23.titans.shape.WhaleShape;
import com.kingtalon23.titans.shape.WormShape;
import com.kingtalon23.titans.wake.BearRise;
import com.kingtalon23.titans.wake.BipedRise;
import com.kingtalon23.titans.wake.CrawlerRise;
import com.kingtalon23.titans.wake.FlyerRise;
import com.kingtalon23.titans.wake.GroundedRiseSequence;
import com.kingtalon23.titans.wake.QuadRise;
import com.kingtalon23.titans.wake.SandwichRise;
import com.kingtalon23.titans.wake.TitanRiseSequence;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

public record TitanSpecies(
        String id,
        String title,
        Grow grow,
        Live live,
        @Nullable Wakes wakes,
        @Nullable Digs digs,
        Runnable load) {
    public interface Grow {
        TitanShape of(TitanSkin skin, long seed, double scale, @Nullable String cls);
    }

    public interface Live {
        TitanBody of(TitanShape g, Function<String, Bone> bone, long seed);
    }

    public interface Wakes {
        TitanRiseSequence of(TitanShape g, double hill);
    }

    public interface Digs {
        double at(double x, double z, double hill);
    }

    private static final Map<String, TitanSpecies> ALL = new LinkedHashMap<>();
    public static final TitanSpecies GOLEM =
            add(
                    new TitanSpecies(
                            "golem",
                            "Mountain Golem",
                            GolemShape::new,
                            BipedalWalker::new,
                            GroundedRiseSequence::new,
                            GroundedRiseSequence::digs,
                            BipedalWalker::load));

    public static final TitanSpecies STINGRAY =
            add(
                    new TitanSpecies(
                            "stingray",
                            "Stingray",
                            RayShape::new,
                            SwimmerBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("stingray")));

    public static final TitanSpecies VULTURE =
            add(
                    new TitanSpecies(
                            "vulture",
                            "Mesa Vulture",
                            VultureShape::new,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("vulture")));
    public static final TitanSpecies VOLCANO =
            add(
                    new TitanSpecies(
                            "volcano",
                            "Volcano Dragon",
                            DragonShape::new,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("volcano")));
    public static final TitanSpecies DRAGON =
            add(
                    new TitanSpecies(
                            "dragon",
                            "Dragon",
                            DragonShape::wyvern,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("volcano")));
    public static final TitanSpecies SPIDER =
            add(
                    new TitanSpecies(
                            "spider",
                            "Cave Spider",
                            SpiderShape::new,
                            CrawlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            () -> {}));
    public static final TitanSpecies SNAKE =
            add(
                    new TitanSpecies(
                            "snake",
                            "Rolling Hill Snake",
                            SnakeShape::new,
                            SerpentBody::new,
                            null,
                            null,
                            () -> {}));
    public static final TitanSpecies WORM =
            add(
                    new TitanSpecies(
                            "worm",
                            "The Deep Worm",
                            WormShape::new,
                            WormBody::new,
                            null,
                            null,
                            () -> {}));
    public static final TitanSpecies TURTLE =
            add(
                    new TitanSpecies(
                            "turtle",
                            "Turtle Island",
                            TurtleShape::new,
                            TurtleBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("turtle")));
    public static final TitanSpecies WHALE =
            add(
                    new TitanSpecies(
                            "whale",
                            "Whale Island",
                            WhaleShape::new,
                            WhaleBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("whale")));
    public static final TitanSpecies CRAB =
            add(
                    new TitanSpecies(
                            "crab",
                            "Mushroom Crab",
                            CrabShape::new,
                            ScuttlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            ScuttlerBody::load));
    public static final TitanSpecies MAMMOTH =
            add(
                    new TitanSpecies(
                            "mammoth",
                            "Avalanche Mammoth",
                            MammothShape::new,
                            MammothWalker::new,
                            QuadRise::new,
                            QuadRise::digs,
                            MammothWalker::load));
    public static final TitanSpecies KRAKEN =
            add(
                    new TitanSpecies(
                            "kraken",
                            "Atoll Kraken",
                            KrakenShape::new,
                            KrakenBody::new,
                            null,
                            null,
                            KrakenBody::load));
    public static final TitanSpecies WRECK =
            add(
                    new TitanSpecies(
                            "wreck",
                            "Shipwreck Crab",
                            CrabShape::wreck,
                            ScuttlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            ScuttlerBody::load));
    public static final TitanSpecies TORTOISE =
            add(
                    new TitanSpecies(
                            "tortoise",
                            "Geyser Tortoise",
                            TortoiseShape::new,
                            TortoiseWalker::new,
                            QuadRise::new,
                            QuadRise::digs,
                            TortoiseWalker::load));
    public static final TitanSpecies REDWOOD =
            add(
                    new TitanSpecies(
                            "redwood",
                            "Redwood Walker",
                            RedwoodShape::new,
                            RedwoodWalker::new,
                            BipedRise::new,
                            BipedRise::digs,
                            RedwoodWalker::load));
    static final TitanSpecies ARCH =
            add(
                    new TitanSpecies(
                            "arch",
                            "Arch Strider",
                            ArchShape::new,
                            ArchWalker::new,
                            BipedRise::new,
                            BipedRise::digs,
                            ArchWalker::load));
    public static final TitanSpecies BIGHORN =
            add(
                    new TitanSpecies(
                            "bighorn",
                            "Gorge Ram",
                            BighornShape::new,
                            BighornBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            BighornBody::load));
    public static final TitanSpecies REX =
            add(
                    new TitanSpecies(
                            "rex",
                            "Bone Field Rex",
                            RexShape::new,
                            RexWalker::new,
                            BipedRise::new,
                            BipedRise::digs,
                            RexWalker::load));
    public static final TitanSpecies TOAD =
            add(
                    new TitanSpecies(
                            "toad",
                            "Oasis Toad",
                            ToadShape::new,
                            ToadBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            ToadBody::load));
    public static final TitanSpecies BEAR =
            add(
                    new TitanSpecies(
                            "bear",
                            "Hollow Bear",
                            BearShape::new,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));
    public static final TitanSpecies MANTIS =
            add(
                    new TitanSpecies(
                            "mantis",
                            "Ghostwood Mantis",
                            MantisShape::new,
                            MantisBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            MantisBody::load));
    public static final TitanSpecies STAG =
            add(
                    new TitanSpecies(
                            "stag",
                            "Grove Stag",
                            StagShape::new,
                            BighornBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            BighornBody::load));
    public static final TitanSpecies LYNX =
            add(
                    new TitanSpecies(
                            "lynx",
                            "Snowdrift Lynx",
                            LynxShape::new,
                            LynxBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            LynxBody::load));
    public static final TitanSpecies MOTH =
            add(
                    new TitanSpecies(
                            "moth",
                            "Ember Moth",
                            MothShape::new,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("moth")));
    public static final TitanSpecies SCORPION =
            add(
                    new TitanSpecies(
                            "scorpion",
                            "Tar Scorpion",
                            CrabShape::scorpion,
                            ScuttlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            ScuttlerBody::load));
    public static final TitanSpecies SKYRAY =
            add(
                    new TitanSpecies(
                            "skyray",
                            "Skyray",
                            SkyrayShape::new,
                            FlyingBody::new,
                            null,
                            null,
                            () -> FlyingBody.load("skyray")));
    public static final TitanSpecies SKYWHALE =
            add(
                    new TitanSpecies(
                            "skywhale",
                            "Sky Whale",
                            WhaleShape::sky,
                            WhaleBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("skywhale")));
    public static final TitanSpecies CENTIPEDE =
            add(
                    new TitanSpecies(
                            "centipede",
                            "Stone Forest Centipede",
                            CentipedeShape::new,
                            SerpentBody::new,
                            null,
                            null,
                            () -> {}));
    public static final TitanSpecies BAT =
            add(
                    new TitanSpecies(
                            "bat",
                            "Stalactite Bat",
                            BatShape::new,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("bat")));
    public static final TitanSpecies OWL =
            add(
                    new TitanSpecies(
                            "owl",
                            "Pine Owl",
                            OwlShape::new,
                            FlyingBody::new,
                            FlyerRise::new,
                            FlyerRise::digs,
                            () -> FlyingBody.load("owl")));
    public static final TitanSpecies MAGMATOAD =
            add(
                    new TitanSpecies(
                            "magmatoad",
                            "Magma Toad",
                            ToadShape::magma,
                            ToadBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            ToadBody::load));
    public static final TitanSpecies LIONFISH =
            add(
                    new TitanSpecies(
                            "lionfish",
                            "Coral Lionfish",
                            LionfishShape::new,
                            SwimmerBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("lionfish")));
    public static final TitanSpecies ANGLER =
            add(
                    new TitanSpecies(
                            "angler",
                            "Trench Angler",
                            AnglerShape::new,
                            SwimmerBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("angler")));
    public static final TitanSpecies SEAL =
            add(
                    new TitanSpecies(
                            "seal",
                            "Berg Seal",
                            SealShape::new,
                            SwimmerBody::new,
                            null,
                            null,
                            () -> SwimmerBody.load("seal")));
    public static final TitanSpecies SANDWICH =
            add(
                    new TitanSpecies(
                            "sandwich",
                            "Sandwich Titan",
                            SandwichShape::new,
                            SandwichBody::new,
                            SandwichRise::new,
                            SandwichRise::digs,
                            SandwichBody::load));
    public static final TitanSpecies HEDGEHOG =
            add(
                    new TitanSpecies(
                            "hedgehog",
                            "Cactus Hedgehog",
                            BearShape::hedgehog,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));
    public static final TitanSpecies SANDMOLE =
            add(
                    new TitanSpecies(
                            "sandmole",
                            "Sandstone Mole",
                            BearShape::sandmole,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));
    public static final TitanSpecies PORCUPINE =
            add(
                    new TitanSpecies(
                            "porcupine",
                            "Icicle Porcupine",
                            BearShape::porcupine,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));
    static final TitanSpecies FROSTBEAR =
            add(
                    new TitanSpecies(
                            "frostbear",
                            "Frost Cave Bear",
                            BearShape::frostbear,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));
    static final TitanSpecies ASHHOUND =
            add(
                    new TitanSpecies(
                            "ashhound",
                            "Ash Hound",
                            LynxShape::ashhound,
                            LynxBody::new,
                            QuadRise::new,
                            QuadRise::digs,
                            LynxBody::load));
    public static final TitanSpecies OREBEETLE =
            add(
                    new TitanSpecies(
                            "orebeetle",
                            "Ore Beetle",
                            CrabShape::orebeetle,
                            ScuttlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            ScuttlerBody::load));
    static final TitanSpecies CINDERCRAB =
            add(
                    new TitanSpecies(
                            "cindercrab",
                            "Cinder Crab",
                            CrabShape::cindercrab,
                            ScuttlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            ScuttlerBody::load));
    public static final TitanSpecies AMBERTICK =
            add(
                    new TitanSpecies(
                            "ambertick",
                            "Amber Tick",
                            SpiderShape::ambertick,
                            CrawlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            () -> {}));
    static final TitanSpecies HIVEMOTHER =
            add(
                    new TitanSpecies(
                            "hivemother",
                            "Hivemother",
                            SpiderShape::hivemother,
                            CrawlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            () -> {}));
    public static final TitanSpecies SEWERCROC =
            add(
                    new TitanSpecies(
                            "sewercroc",
                            "Sewer Croc",
                            TortoiseShape::sewercroc,
                            TortoiseWalker::new,
                            QuadRise::new,
                            QuadRise::digs,
                            TortoiseWalker::load));
    static final TitanSpecies LAVAEEL =
            add(
                    new TitanSpecies(
                            "lavaeel",
                            "Lava Eel",
                            SnakeShape::lavaeel,
                            SerpentBody::new,
                            null,
                            null,
                            () -> {}));
    static final TitanSpecies MINESHAFTWURM =
            add(
                    new TitanSpecies(
                            "mineshaftwurm",
                            "Mineshaft Wurm",
                            WormShape::mineshaft,
                            WormBody::new,
                            null,
                            null,
                            () -> {}));
    static final TitanSpecies DRIFTWING =
            add(
                    new TitanSpecies(
                            "driftwing",
                            "Driftwing",
                            VultureShape::driftwing,
                            FlyingBody::new,
                            null,
                            null,
                            () -> FlyingBody.load("vulture")));
    public static final TitanSpecies GEODEDRIFTER =
            add(
                    new TitanSpecies(
                            "geodedrifter",
                            "Geode Drifter",
                            MothShape::geodedrifter,
                            FlyingBody::new,
                            null,
                            null,
                            () -> FlyingBody.load("moth")));
    static final TitanSpecies GREATROOT =
            add(
                    new TitanSpecies(
                            "greatroot",
                            "Petrified Greatroot",
                            RedwoodShape::greatroot,
                            RedwoodWalker::new,
                            BipedRise::new,
                            BipedRise::digs,
                            RedwoodWalker::load));
    public static final TitanSpecies DEEPROOT =
            add(
                    new TitanSpecies(
                            "deeproot",
                            "Deeproot",
                            SpiderShape::deeproot,
                            CrawlerBody::new,
                            CrawlerRise::new,
                            CrawlerRise::digs,
                            () -> {}));
    public static final TitanSpecies SLOTH =
            add(
                    new TitanSpecies(
                            "sloth",
                            "Sloth Titan",
                            SlothShape::new,
                            BearBody::new,
                            BearRise::new,
                            BearRise::digs,
                            BearBody::load));

    public double usual() {
        return this == SPIDER || this == AMBERTICK
                ? 0.6
                : this == WORM || this == MINESHAFTWURM
                        ? 2
                        : this == TURTLE
                                ? 1.5
                                : this == SKYWHALE
                                        ? 0.8
                                        : this == CRAB || this == OREBEETLE || this == CINDERCRAB
                                                ? 1.0
                                                : this == MAMMOTH
                                                        ? 1.2
                                                        : this == TORTOISE || this == REX
                                                                ? 1.3
                                                                : this == REDWOOD
                                                                                || this == GREATROOT
                                                                        ? 0.65
                                                                        : this == VOLCANO
                                                                                ? 2.2
                                                                                : this == DRAGON
                                                                                        ? 1.95
                                                                                        : this
                                                                                                        == SLOTH
                                                                                                ? 1.15
                                                                                                : this
                                                                                                                == ARCH
                                                                                                        ? 1.1
                                                                                                        : this
                                                                                                                                == BIGHORN
                                                                                                                        || this
                                                                                                                                == STAG
                                                                                                                ? 1.1
                                                                                                                : this
                                                                                                                                == SEWERCROC
                                                                                                                        ? 0.8
                                                                                                                        : this
                                                                                                                                        == MAGMATOAD
                                                                                                                                ? 0.72
                                                                                                                                : 1;
    }

    public double most() {
        return this == MOTH || this == GEODEDRIFTER
                ? MothShape.MAX
                : this == LYNX || this == ASHHOUND
                        ? LynxShape.MAX
                        : this == BEAR
                                        || this == HEDGEHOG
                                        || this == SANDMOLE
                                        || this == PORCUPINE
                                        || this == FROSTBEAR
                                ? BearShape.MAX
                                : this == SLOTH
                                        ? SlothShape.MAX
                                        : this == MANTIS
                                                ? MantisShape.MAX
                                                : this == TURTLE
                                                        ? 1.55
                                                        : this == WHALE
                                                                ? 1
                                                                : this == SKYWHALE
                                                                                || this == REDWOOD
                                                                                || this == GREATROOT
                                                                        ? 0.8
                                                                        : this == KRAKEN
                                                                                ? 1.3
                                                                                : this == VOLCANO
                                                                                                || this
                                                                                                        == DRAGON
                                                                                        ? 2.3
                                                                                        : this
                                                                                                        == REX
                                                                                                ? RexShape
                                                                                                        .MAX
                                                                                                : this
                                                                                                                == ARCH
                                                                                                        ? ArchShape
                                                                                                                .MAX
                                                                                                        : this
                                                                                                                        == BIGHORN
                                                                                                                ? BighornShape
                                                                                                                        .MAX
                                                                                                                : this
                                                                                                                                == STAG
                                                                                                                        ? StagShape
                                                                                                                                .MAX
                                                                                                                        : this
                                                                                                                                                == TOAD
                                                                                                                                        || this
                                                                                                                                                == MAGMATOAD
                                                                                                                                ? ToadShape
                                                                                                                                        .MAX
                                                                                                                                : this
                                                                                                                                                == SANDWICH
                                                                                                                                        ? SandwichShape
                                                                                                                                                .MAX
                                                                                                                                        : TitanSpawner
                                                                                                                                                .MAX_SCALE;
    }

    public double least() {
        return this == REDWOOD || this == GREATROOT
                ? 0.36
                : this == DRAGON ? 1.85 : TitanSpawner.MIN_SCALE;
    }

    boolean wades() {
        return this == WRECK;
    }

    public boolean clings() {
        return this == SPIDER || this == AMBERTICK || this == HIVEMOTHER;
    }

    public boolean underground() {
        return clings()
                || this == OREBEETLE
                || this == FROSTBEAR
                || this == CINDERCRAB
                || this == BAT;
    }

    public boolean hides() {
        return this == LYNX
                || this == ASHHOUND
                || this == MOTH
                || this == BEAR
                || this == SLOTH
                || this == HEDGEHOG
                || this == SANDMOLE
                || this == PORCUPINE
                || this == FROSTBEAR
                || this == MANTIS
                || this == VULTURE
                || this == BAT
                || this == OWL
                || this == CRAB
                || this == WRECK
                || this == SCORPION
                || this == OREBEETLE
                || this == CINDERCRAB
                || this == MAMMOTH
                || this == TORTOISE
                || this == SEWERCROC
                || this == REDWOOD
                || this == GREATROOT
                || this == DEEPROOT
                || this == KRAKEN
                || this == VOLCANO
                || this == DRAGON
                || this == REX
                || this == ARCH
                || this == BIGHORN
                || this == STAG
                || this == TOAD
                || this == MAGMATOAD
                || this == SANDWICH;
    }

    public boolean buriesWild() {
        return wakes() != null
                && !underground()
                && !perches()
                && !cones()
                && !wades()
                && this != REX
                && this != ARCH
                && this != REDWOOD
                && this != GREATROOT
                && this != DEEPROOT
                && this != CRAB
                && this != SCORPION
                && this != MANTIS;
    }

    @javax.annotation.Nullable
    public String wildClass() {
        return this == DRAGON
                ? "primordial"
                : this == MOTH
                                || this == GEODEDRIFTER
                                || this == DRIFTWING
                                || this == HIVEMOTHER
                                || this == MINESHAFTWURM
                                || this == GREATROOT
                                || this == DEEPROOT
                        ? "titan"
                        : this == AMBERTICK
                                ? "elite"
                                : this == LYNX
                                                || this == ASHHOUND
                                                || this == BEAR
                                                || this == HEDGEHOG
                                                || this == SANDMOLE
                                                || this == PORCUPINE
                                                || this == FROSTBEAR
                                                || this == SCORPION
                                                || this == OREBEETLE
                                                || this == CINDERCRAB
                                                || this == SEWERCROC
                                                || this == LAVAEEL
                                                || this == BAT
                                                || this == OWL
                                                || this == MAGMATOAD
                                                || this == LIONFISH
                                                || this == ANGLER
                                                || this == SEAL
                                        ? "brute"
                                        : this == MANTIS
                                                        || this == SKYRAY
                                                        || this == SKYWHALE
                                                        || this == CENTIPEDE
                                                        || this == SANDWICH
                                                ? "titan"
                                                : this == CRAB
                                                                || this == MAMMOTH
                                                                || this == TORTOISE
                                                                || this == REDWOOD
                                                                || this == REX
                                                        ? "titan"
                                                        : this == WRECK
                                                                ? "brute"
                                                                : this == ARCH || this == TOAD
                                                                        ? "colossus"
                                                                        : this == BIGHORN
                                                                                        || this
                                                                                                == STAG
                                                                                ? "titan"
                                                                                : null;
    }

    public double wildSize() {
        return this == LYNX || this == ASHHOUND
                ? 1 / 0.6
                : this == CRAB
                        ? 1.25
                        : this == MAMMOTH
                                ? 1.2
                                : this == TORTOISE || this == REX
                                        ? 1.3
                                        : this == REDWOOD || this == GREATROOT
                                                ? 0.4
                                                : this == VOLCANO
                                                        ? 1.1
                                                        : this == ARCH
                                                                ? 0.733
                                                                : this == BIGHORN || this == STAG
                                                                        ? 1.1
                                                                        : 1;
    }

    public boolean winds() {
        return this == SNAKE
                || this == WORM
                || this == CENTIPEDE
                || this == LAVAEEL
                || this == MINESHAFTWURM;
    }

    public boolean deep() {
        return this == WORM || this == MINESHAFTWURM;
    }

    public boolean far() {
        return flies() || winds() || floats() || sands();
    }

    public boolean sands() {
        return false;
    }

    public boolean ices() {
        return false;
    }

    public boolean flies() {
        return this == VULTURE
                || this == VOLCANO
                || this == DRAGON
                || this == SKYRAY
                || this == SKYWHALE
                || this == BAT
                || this == OWL
                || this == DRIFTWING
                || this == GEODEDRIFTER;
    }

    public boolean cones() {
        return this == VOLCANO;
    }

    public boolean perches() {
        return this == VULTURE || this == MOTH || this == BAT || this == OWL;
    }

    public double varies(double usual) {
        return this == MAMMOTH
                        || this == BIGHORN
                        || this == VULTURE
                        || this == REX
                        || this == SPIDER
                        || this == SNAKE
                        || this == CENTIPEDE
                ? Math.max(usual, 0.15)
                : this == TURTLE || this == WHALE || this == SKYWHALE
                        ? Math.max(usual, 0.18)
                        : usual;
    }

    public boolean swims() {
        return this == STINGRAY
                || this == TURTLE
                || this == WHALE
                || this == KRAKEN
                || this == LIONFISH
                || this == ANGLER
                || this == SEAL;
    }

    public boolean floats() {
        return this == TURTLE || this == WHALE || this == KRAKEN;
    }

    public int estimatedGridCount() {
        if (this == CRAB
                || this == WRECK
                || this == SCORPION
                || this == OREBEETLE
                || this == CINDERCRAB) return 21;
        if (this == DRAGON
                || this == VOLCANO
                || this == VULTURE
                || this == DRIFTWING
                || this == MANTIS) return 19;
        if (this == SPIDER
                || this == BAT
                || this == OWL
                || this == SKYRAY
                || this == SNAKE
                || this == LAVAEEL
                || this == WORM
                || this == MINESHAFTWURM) return 18;
        if (this == KRAKEN) return 16;
        if (this == MAMMOTH
                || this == TURTLE
                || this == AMBERTICK
                || this == HIVEMOTHER
                || this == DEEPROOT) return 14;
        if (this == MOTH
                || this == GEODEDRIFTER
                || this == LYNX
                || this == ASHHOUND
                || this == STINGRAY
                || this == LIONFISH
                || this == ANGLER
                || this == SEAL
                || this == BIGHORN
                || this == STAG) return 13;
        if (this == REX || this == CENTIPEDE) return 11;
        if (this == WHALE || this == SKYWHALE) return 10;
        if (this == SANDWICH) return 2;
        return 12;
    }

    public int estimatedGridCount(@Nullable String[] lost) {
        int n = estimatedGridCount();
        return lost == null ? n : Math.max(1, n - lost.length);
    }

    private static TitanSpecies add(TitanSpecies k) {
        ALL.put(k.id, k);
        return k;
    }

    public static Iterable<TitanSpecies> all() {
        return ALL.values();
    }

    public static String names() {
        return ALL.keySet().toString();
    }

    @Nullable
    public static TitanSpecies of(String id) {
        return ALL.get(id);
    }
}
