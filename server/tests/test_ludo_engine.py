"""Comprehensive unit tests for the authoritative Ludo engine."""

from __future__ import annotations

import pytest

from app.ludo_engine import (
    BASE_STEP,
    FINISH_STEP,
    HOME_LANE_ENTRY_STEP,
    SAFE_TRACK_INDICES,
    START_INDEX,
    LudoEngine,
    MoveEventType,
    PlayerColor,
    RuleError,
    TurnPhase,
    secure_roll_dice,
)


class ScriptedDice:
    def __init__(self, values: list[int]) -> None:
        self.values = list(values)
        self.idx = 0

    def __call__(self) -> int:
        assert self.idx < len(self.values), "Ran out of scripted dice values"
        val = self.values[self.idx]
        self.idx += 1
        return val


def test_secure_dice_range() -> None:
    seen = {secure_roll_dice() for _ in range(300)}
    assert seen == {1, 2, 3, 4, 5, 6}


def test_player_count_validation() -> None:
    with pytest.raises(RuleError):
        LudoEngine([("p1", PlayerColor.RED)])
    with pytest.raises(RuleError):
        LudoEngine(
            [
                ("p1", PlayerColor.RED),
                ("p2", PlayerColor.RED),
            ]
        )


def test_turn_order_clockwise_by_color() -> None:
    engine = LudoEngine(
        [
            ("p_blue", PlayerColor.BLUE),
            ("p_red", PlayerColor.RED),
            ("p_yellow", PlayerColor.YELLOW),
            ("p_green", PlayerColor.GREEN),
        ]
    )
    assert [p.color for p in engine.players] == [
        PlayerColor.RED,
        PlayerColor.GREEN,
        PlayerColor.YELLOW,
        PlayerColor.BLUE,
    ]
    assert engine.current_player.color == PlayerColor.RED


def test_cannot_leave_base_without_six_auto_skips_turn() -> None:
    dice = ScriptedDice([4, 2])
    engine = LudoEngine(
        [("p1", PlayerColor.RED), ("p2", PlayerColor.BLUE)],
        dice_roller=dice,
    )
    val, events = engine.roll_dice("p1")
    assert val == 4
    assert any(e.event_type == MoveEventType.NO_LEGAL_MOVES for e in events)
    assert engine.current_player.player_id == "p2"
    assert engine.phase == TurnPhase.WAITING_FOR_ROLL


def test_wrong_player_cannot_roll_or_move() -> None:
    dice = ScriptedDice([6])
    engine = LudoEngine(
        [("p1", PlayerColor.RED), ("p2", PlayerColor.BLUE)],
        dice_roller=dice,
    )
    with pytest.raises(RuleError):
        engine.roll_dice("p2")
    engine.roll_dice("p1")
    with pytest.raises(RuleError):
        engine.move_token("p2", 0)
    with pytest.raises(RuleError):
        engine.roll_dice("p1")


def test_six_leaves_base_and_grants_extra_turn() -> None:
    dice = ScriptedDice([6, 3])
    engine = LudoEngine(
        [("p1", PlayerColor.RED), ("p2", PlayerColor.BLUE)],
        dice_roller=dice,
    )
    engine.roll_dice("p1")
    assert engine.legal_token_ids == [0, 1, 2, 3]
    events = engine.move_token("p1", 0)
    assert engine.get_player("p1").tokens[0].step == 0
    assert any(e.event_type == MoveEventType.TOKEN_LEFT_BASE for e in events)
    assert any(e.event_type == MoveEventType.EXTRA_TURN for e in events)
    assert engine.current_player.player_id == "p1"
    assert engine.phase == TurnPhase.WAITING_FOR_ROLL

    engine.roll_dice("p1")
    engine.move_token("p1", 0)
    assert engine.get_player("p1").tokens[0].step == 3
    assert engine.current_player.player_id == "p2"


def test_three_consecutive_sixes_forfeit_turn() -> None:
    dice = ScriptedDice([6, 6, 6])
    engine = LudoEngine(
        [("p1", PlayerColor.RED), ("p2", PlayerColor.GREEN)],
        dice_roller=dice,
    )
    engine.roll_dice("p1")
    engine.move_token("p1", 0)
    engine.roll_dice("p1")
    engine.move_token("p1", 0)
    val, events = engine.roll_dice("p1")
    assert val == 6
    assert any(e.event_type == MoveEventType.THREE_SIXES_FORFEIT for e in events)
    assert engine.current_player.player_id == "p2"
    assert engine.consecutive_sixes == 0


def test_capture_sends_opponent_home_and_grants_extra_turn() -> None:
    # Green starts at index 13. Red starts at 0.
    # Place Red token at step 14 (track 14, NOT safe). Place Green token at step 0 (track 13).
    # Green rolls 1 -> lands on track 14 -> captures Red!
    dice = ScriptedDice([1, 2])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_green", PlayerColor.GREEN)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    green = engine.get_player("p_green")
    red.tokens[0].step = 14
    green.tokens[0].step = 0
    assert red.tokens[0].to_track_index(PlayerColor.RED) == 14
    assert 14 not in SAFE_TRACK_INDICES

    # Move turn to green
    engine.current_turn_index = 1
    engine.roll_dice("p_green")
    events = engine.move_token("p_green", 0)
    assert any(e.event_type == MoveEventType.TOKEN_CAPTURED for e in events)
    assert red.tokens[0].step == BASE_STEP
    assert red.times_captured == 1
    assert green.captures_made == 1
    # Extra turn granted to Green
    assert engine.current_player.player_id == "p_green"


def test_safe_square_blocks_capture() -> None:
    # Track index 13 is GREEN start (safe square).
    dice = ScriptedDice([1])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_green", PlayerColor.GREEN)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    green = engine.get_player("p_green")
    red.tokens[0].step = 12  # track 12
    green.tokens[0].step = 0  # track 13 (safe!)

    engine.roll_dice("p_red")
    events = engine.move_token("p_red", 0)
    assert any(e.event_type == MoveEventType.LANDED_SAFE for e in events)
    assert not any(e.event_type == MoveEventType.TOKEN_CAPTURED for e in events)
    assert green.tokens[0].step == 0
    assert red.tokens[0].to_track_index(PlayerColor.RED) == START_INDEX[PlayerColor.GREEN]


def test_multiple_tokens_on_same_square_stack_and_all_captured() -> None:
    dice = ScriptedDice([2])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_green", PlayerColor.GREEN)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    green = engine.get_player("p_green")
    red.tokens[0].step = 15  # track 15 (unsafe)
    red.tokens[1].step = 15  # track 15 (stacked)
    green.tokens[0].step = 0  # track 13 -> +2 = track 15

    engine.current_turn_index = 1
    engine.roll_dice("p_green")
    events = engine.move_token("p_green", 0)
    captured_events = [e for e in events if e.event_type == MoveEventType.TOKEN_CAPTURED]
    assert len(captured_events) == 2
    assert red.tokens[0].step == BASE_STEP
    assert red.tokens[1].step == BASE_STEP
    assert green.captures_made == 2


def test_exact_roll_to_finish_and_home_lane_entry() -> None:
    dice = ScriptedDice([5, 4, 2])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_blue", PlayerColor.BLUE)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    red.tokens[0].step = 49
    engine.roll_dice("p_red")
    events = engine.move_token("p_red", 0)
    assert red.tokens[0].step == 54
    assert red.tokens[0].step >= HOME_LANE_ENTRY_STEP
    assert any(e.event_type == MoveEventType.ENTERED_HOME_LANE for e in events)

    # Blue rolls 4 -> cannot leave base -> turn back to Red
    engine.roll_dice("p_blue")
    assert engine.current_player.player_id == "p_red"

    # Red needs exact 2 to finish (54 + 2 = 56)
    engine.roll_dice("p_red")
    events = engine.move_token("p_red", 0)
    assert red.tokens[0].step == FINISH_STEP
    assert any(e.event_type == MoveEventType.TOKEN_FINISHED for e in events)
    assert any(e.event_type == MoveEventType.EXTRA_TURN for e in events)


def test_overshoot_home_cannot_move() -> None:
    dice = ScriptedDice([3])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_blue", PlayerColor.BLUE)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    red.tokens[0].step = 54  # Needs 2, rolls 3 -> no legal moves
    engine.roll_dice("p_red")
    assert engine.current_player.player_id == "p_blue"
    assert red.tokens[0].step == 54


def test_game_over_and_rankings() -> None:
    dice = ScriptedDice([1])
    engine = LudoEngine(
        [("p_red", PlayerColor.RED), ("p_green", PlayerColor.GREEN)],
        dice_roller=dice,
    )
    red = engine.get_player("p_red")
    for i in range(3):
        red.tokens[i].step = FINISH_STEP
    red.tokens[3].step = FINISH_STEP - 1

    engine.roll_dice("p_red")
    events = engine.move_token("p_red", 3)
    assert engine.is_game_over
    assert engine.winner_id == "p_red"
    assert engine.rankings == ["p_red", "p_green"]
    assert any(e.event_type == MoveEventType.PLAYER_FINISHED for e in events)
    assert any(e.event_type == MoveEventType.GAME_OVER for e in events)


def test_three_player_game_continues_after_first_finishes() -> None:
    dice = ScriptedDice([1, 2])
    engine = LudoEngine(
        [
            ("p1", PlayerColor.RED),
            ("p2", PlayerColor.GREEN),
            ("p3", PlayerColor.YELLOW),
        ],
        dice_roller=dice,
    )
    p1 = engine.get_player("p1")
    for i in range(3):
        p1.tokens[i].step = FINISH_STEP
    p1.tokens[3].step = FINISH_STEP - 1

    engine.roll_dice("p1")
    engine.move_token("p1", 3)
    assert not engine.is_game_over
    assert engine.rankings == ["p1"]
    assert engine.current_player.player_id == "p2"


def test_snapshot_contains_expected_fields() -> None:
    engine = LudoEngine([("p1", PlayerColor.RED), ("p2", PlayerColor.BLUE)])
    snap = engine.snapshot()
    assert snap["phase"] == "WAITING_FOR_ROLL"
    assert snap["current_turn_player_id"] == "p1"
    assert len(snap["players"]) == 2
    assert len(snap["players"][0]["tokens"]) == 4
