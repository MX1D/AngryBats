package net.mx1d.angrybats.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.UUID;

public class BatTest {
    private static final BlockPos ROOF = new BlockPos(4, 5, 4);

    @GameTest(maxTicks = 200)
    public void sleepingBatBitesWhoeverComesClose(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = sleepingBat(helper);
        helper.startSequence()
            .thenIdle(20)
            .thenExecute(() -> helper.assertTrue(bat.isResting(), "nobody is close yet"))
            .thenExecute(() -> approach(helper, player))
            .thenWaitUntil(() -> helper.assertTrue(player.getHealth() < player.getMaxHealth(), "no bite"))
            .thenExecute(() -> helper.assertTrue(player.getLastDamageSource().getEntity() == bat, "hurt by something else"))
            .thenExecute(() -> leave(player))
            .thenSucceed();
    }

    @GameTest(maxTicks = 200)
    public void flyingBatIgnoresPlayers(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = helper.spawn(EntityTypes.BAT, ROOF.below());
        bat.setResting(false);
        approach(helper, player);
        staysCalm(helper, bat, player);
    }

    @GameTest(maxTicks = 200)
    public void batLandingNextToPlayerStaysCalm(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        approach(helper, player);
        Bat bat = sleepingBat(helper);
        bat.setResting(false);
        bat.tick();
        bat.setResting(true);
        staysCalm(helper, bat, player);
    }

    @GameTest(maxTicks = 200)
    public void creativePlayersAreLeftAlone(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.CREATIVE);
        Bat bat = sleepingBat(helper);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            approach(helper, player);
            staysCalm(helper, bat, player);
        });
    }

    @GameTest
    public void creativePlayerDoesNotShieldOthers(GameTestHelper helper) {
        ServerPlayer builder = join(helper, GameType.CREATIVE);
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = sleepingBat(helper);
        bat.tick();
        builder.snapTo(helper.absoluteVec(new Vec3(4.5, 2, 4.5)));
        approach(helper, player);
        bat.tick();
        helper.assertTrue(bat.getTarget() == player, "it should go for the other player");
        leave(builder);
        leave(player);
        helper.succeed();
    }

    @GameTest(maxTicks = 200)
    public void followsIntoTunnels(GameTestHelper helper) {
        for (BlockPos pos : BlockPos.betweenClosed(3, 4, 6, 5, 4, 7)) helper.setBlock(pos, Blocks.STONE);
        for (BlockPos pos : BlockPos.betweenClosed(3, 1, 0, 5, 1, 7)) helper.setBlock(pos, Blocks.STONE);
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        angryBat(helper, player);
        player.snapTo(helper.absoluteVec(new Vec3(4.5, 2, 7.7)));
        helper.succeedWhen(() -> {
            helper.assertTrue(player.getHealth() < player.getMaxHealth(), "no bite");
            leave(player);
        });
    }

    @GameTest
    public void doesNotBiteThroughWalls(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = angryBat(helper, player);
        BlockState wall = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true);
        helper.setBlock(new BlockPos(4, 2, 4), wall);
        helper.setBlock(new BlockPos(4, 3, 4), wall);
        player.snapTo(helper.absoluteVec(new Vec3(4.5, 2, 5.35)));

        for (int i = 0; i < 110; i++) {
            bat.snapTo(helper.absoluteVec(new Vec3(4.5, 3, 4.3)));
            helper.assertTrue(bat.isWithinMeleeAttackRange(player), "too far away to bite");
            bat.tick();
        }
        helper.assertValueEqual(player.getHealth(), player.getMaxHealth(), "health");
        helper.assertTrue(bat.getTargetUnchecked() == null, "it should have given up");
        leave(player);
        helper.succeed();
    }

    @GameTest
    public void peacefulBatsDoNotAttack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Difficulty difficulty = helper.getLevel().getDifficulty();
        server.setDifficulty(Difficulty.PEACEFUL, true);
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = angryBat(helper, player);
        server.setDifficulty(difficulty, true);

        helper.assertFalse(bat.isResting(), "it should still wake up");
        helper.assertTrue(bat.getTargetUnchecked() == null, "it should not be angry");
        leave(player);
        helper.succeed();
    }

    @GameTest
    public void calmsDownWhenPlayerDies(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        calmsDown(helper, player, () -> player.setHealth(0));
    }

    @GameTest
    public void calmsDownWhenPlayerLeaves(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = angryBat(helper, player);
        helper.assertTrue(bat.getTarget() == player, "it should be angry first");
        leave(player);
        bat.tick();
        helper.assertTrue(bat.getTargetUnchecked() == null, "it should have calmed down");
        helper.succeed();
    }

    @GameTest
    public void calmsDownWhenPlayerIsFarAway(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        calmsDown(helper, player, () -> player.snapTo(player.position().add(0, 20, 0)));
    }

    @GameTest
    public void calmsDownWhenPlayerSwitchesToCreative(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        calmsDown(helper, player, () -> player.setGameMode(GameType.CREATIVE));
    }

    @GameTest
    public void calmsDownWhenPlayerChangesDimension(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        calmsDown(helper, player, () -> player.teleportTo(nether, player.getX(), player.getY(), player.getZ(), Set.of(), 0, 0, false));
    }

    @GameTest
    public void calmsDownUnderWater(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        calmsDown(helper, player, () -> helper.setBlock(ROOF.below(), Blocks.WATER));
    }

    @GameTest(maxTicks = 3000)
    public void sleepsAgainAfterChase(GameTestHelper helper) {
        ServerPlayer player = join(helper, GameType.SURVIVAL);
        Bat bat = angryBat(helper, player);
        helper.assertTrue(bat.getTarget() == player, "it should be angry first");
        leave(player);

        for (BlockPos pos : BlockPos.betweenClosed(2, 3, 2, 6, 5, 6)) {
            if (pos.getY() != 4 || pos.getX() % 4 == 2 || pos.getZ() % 4 == 2) helper.setBlock(pos, Blocks.STONE);
        }
        helper.succeedWhen(() -> helper.assertTrue(bat.isResting(), "still flying"));
    }

    private void calmsDown(GameTestHelper helper, ServerPlayer player, Runnable reason) {
        Bat bat = angryBat(helper, player);
        helper.assertTrue(bat.getTarget() == player, "it should be angry first");
        reason.run();
        bat.tick();
        helper.assertTrue(bat.getTargetUnchecked() == null, "it should have calmed down");
        leave(player);
        helper.succeed();
    }

    private void staysCalm(GameTestHelper helper, Bat bat, ServerPlayer player) {
        helper.onEachTick(() -> helper.assertTrue(bat.getTarget() == null, "the bat is angry"));
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(player.getHealth(), player.getMaxHealth(), "health");
            leave(player);
            helper.succeed();
        });
    }

    private Bat sleepingBat(GameTestHelper helper) {
        helper.setBlock(ROOF, Blocks.STONE);
        return helper.spawn(EntityTypes.BAT, ROOF.below());
    }

    private Bat angryBat(GameTestHelper helper, ServerPlayer player) {
        Bat bat = sleepingBat(helper);
        bat.tick();
        approach(helper, player);
        bat.tick();
        return bat;
    }

    private void approach(GameTestHelper helper, ServerPlayer player) {
        player.snapTo(helper.absoluteVec(new Vec3(4.5, 2, 5.5)));
    }

    private ServerPlayer join(GameTestHelper helper, GameType gameType) {
        ServerLevel level = helper.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "tester"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        player.setGameMode(gameType);
        player.snapTo(helper.absoluteVec(new Vec3(4.5, 40, 4.5)));
        return player;
    }

    private void leave(ServerPlayer player) {
        player.level().getServer().getPlayerList().remove(player);
    }
}
