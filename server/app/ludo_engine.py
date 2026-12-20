"""Authoritative traditional Ludo game engine.

Pure Python module independent of FastAPI, databases, and Android UI.
All dice rolls use Python's cryptographically secure `secrets` module.
"""

from __future__ import annotations

import secrets
from dataclasses import dataclass, field
from enum import Enum
from typing import Callable


class PlayerColor(str, Enum):
    RED = "RED"
    GREEN = "GREEN"
    YELLOW = "YELLOW"
    BLUE = "BLUE"


COLOR_ORDER: list[PlayerColor] = [
    PlayerColor.RED,
    PlayerColor.GREEN,
    PlayerColor.YELLOW,
    PlayerColor.BLUE,
]

# Start indices on the 52-square clockwise common track.
# Matches the Android 15x15 Canvas coordinate mapping exactly.
START_INDEX: dict[PlayerColor, int] = {
    PlayerColor.RED: 0,      # (6, 13) moving UP
    PlayerColor.GREEN: 13,   # (1, 6)  moving RIGHT
    PlayerColor.YELLOW: 26,  # (8, 1)  moving DOWN
    PlayerColor.BLUE: 39,    # (13, 8) moving LEFT
}

COMMON_TRACK_SIZE = 52
HOME_LANE_ENTRY_STEP = 51  # steps 51..55 are the 5 colored home-lane cells
FINISH_STEP = 56           # step 56 is the center finishing triangle
BASE_STEP = -1
TOKENS_PER_PLAYER = 4

# 4 start squares + 4 star squares (8 squares ahead of each start)
SAFE_TRACK_INDICES: frozenset[int] = frozenset({0, 8, 13, 21, 26, 34, 39, 47})


class TurnPhase(str, Enum):
    WAITING_FOR_ROLL = "WAITING_FOR_ROLL"
    WAITING_FOR_MOVE = "WAITING_FOR_MOVE"
    GAME_OVER = "GAME_OVER"


class MoveEventType(str, Enum):
    DICE_ROLLED = "DICE_ROLLED"
    THREE_SIXES_FORFEIT = "THREE_SIXES_FORFEIT"
    NO_LEGAL_MOVES = "NO_LEGAL_MOVES"
    TOKEN_LEFT_BASE = "TOKEN_LEFT_BASE"
    TOKEN_MOVED = "TOKEN_MOVED"
    TOKEN_CAPTURED = "TOKEN_CAPTURED"
    LANDED_SAFE = "LANDED_SAFE"
    ENTERED_HOME_LANE = "ENTERED_HOME_LANE"
    TOKEN_FINISHED = "TOKEN_FINISHED"
    PLAYER_FINISHED = "PLAYER_FINISHED"
    EXTRA_TURN = "EXTRA_TURN"
    GAME_OVER = "GAME_OVER"


class RuleError(ValueError):
    """Raised when a player attempts an illegal action."""


@dataclass
class TokenState:
    token_id: int
    step: int = BASE_STEP  # -1=base, 0..50=common track, 51..55=home lane, 56=finished

    def to_track_index(self, color: PlayerColor) -> int | None:
        if 0 <= self.step < HOME_LANE_ENTRY_STEP:
            return (START_INDEX[color] + self.step) % COMMON_TRACK_SIZE
        return None

    @property
    def is_in_base(self) -> bool:
        return self.step == BASE_STEP

    @property
    def is_in_home_lane(self) -> bool:
        return HOME_LANE_ENTRY_STEP <= self.step < FINISH_STEP

    @property
    def is_finished(self) -> bool:
        return self.step == FINISH_STEP


@dataclass
class PlayerState:
    player_id: str
    color: PlayerColor
    tokens: list[TokenState] = field(
        default_factory=lambda: [TokenState(token_id=i) for i in range(TOKENS_PER_PLAYER)]
    )
    captures_made: int = 0
    times_captured: int = 0
    sixes_rolled: int = 0
    turns_taken: int = 0
    finish_rank: int | None = None

    @property
    def has_finished(self) -> bool:
        return all(t.is_finished for t in self.tokens)

    @property
    def finished_count(self) -> int:
        return sum(1 for t in self.tokens if t.is_finished)

    @property
    def base_count(self) -> int:
        return sum(1 for t in self.tokens if t.is_in_base)


@dataclass
class GameEvent:
    event_type: MoveEventType
    player_id: str
    color: str
    token_id: int | None = None
    from_step: int | None = None
    to_step: int | None = None
    dice_value: int | None = None
    captured_player_id: str | None = None
    captured_color: str | None = None
    captured_token_id: int | None = None
    track_index: int | None = None

    def to_dict(self) -> dict:
        return {
            "event_type": self.event_type.value,
            "player_id": self.player_id,
            "color": self.color,
            "token_id": self.token_id,
            "from_step": self.from_step,
            "to_step": self.to_step,
            "dice_value": self.dice_value,
            "captured_player_id": self.captured_player_id,
            "captured_color": self.captured_color,
            "captured_token_id": self.captured_token_id,
            "track_index": self.track_index,
        }


def secure_roll_dice() -> int:
    """Return a cryptographically secure integer in [1, 6]."""
    return secrets.randbelow(6) + 1


class LudoEngine:
    """Authoritative state machine for a 2-4 player traditional Ludo match."""

    def __init__(
        self,
        players: list[tuple[str, PlayerColor]],
        *,
        forfeit_on_three_sixes: bool = True,
        dice_roller: Callable[[], int] | None = None,
    ) -> None:
        if not (2 <= len(players) <= 4):
            raise RuleError("Ludo requires between 2 and 4 players.")
        colors = [c for _, c in players]
        if len(set(colors)) != len(colors):
            raise RuleError("Each player must have a unique color.")
        player_ids = [pid for pid, _ in players]
        if len(set(player_ids)) != len(player_ids):
            raise RuleError("Each player must have a unique player_id.")

        # Order players clockwise around the board starting from RED -> GREEN -> YELLOW -> BLUE.
        ordered = sorted(players, key=lambda pair: COLOR_ORDER.index(pair[1]))
        self.players: list[PlayerState] = [
            PlayerState(player_id=pid, color=color) for pid, color in ordered
        ]
        self._player_map: dict[str, PlayerState] = {p.player_id: p for p in self.players}
        self.forfeit_on_three_sixes = forfeit_on_three_sixes
        self._dice_roller = dice_roller or secure_roll_dice

        self.current_turn_index: int = 0
        self.phase: TurnPhase = TurnPhase.WAITING_FOR_ROLL
        self.last_dice: int | None = None
        self.consecutive_sixes: int = 0
        self.legal_token_ids: list[int] = []
        self.rankings: list[str] = []
        self.move_sequence: int = 0
        self.turn_number: int = 1
        self.last_events: list[GameEvent] = []

    @property
    def current_player(self) -> PlayerState:
        return self.players[self.current_turn_index]

    @property
    def is_game_over(self) -> bool:
        return self.phase == TurnPhase.GAME_OVER

    @property
    def winner_id(self) -> str | None:
        return self.rankings[0] if self.rankings else None

    def get_player(self, player_id: str) -> PlayerState:
        if player_id not in self._player_map:
            raise RuleError(f"Unknown player: {player_id}")
        return self._player_map[player_id]

    def get_legal_moves(self, player: PlayerState, dice_value: int) -> list[int]:
        """Return token_ids that can legally move given `dice_value`."""
        legal: list[int] = []
        for token in player.tokens:
            if token.is_finished:
                continue
            if token.is_in_base:
                if dice_value == 6:
                    legal.append(token.token_id)
            else:
                if token.step + dice_value <= FINISH_STEP:
                    legal.append(token.token_id)
        return legal

    def roll_dice(self, player_id: str) -> tuple[int, list[GameEvent]]:
        """Roll dice for the active player and advance phase or turn if needed."""
        if self.is_game_over:
            raise RuleError("Game is already finished.")
        player = self.current_player
        if player.player_id != player_id:
            raise RuleError("It is not your turn.")
        if self.phase != TurnPhase.WAITING_FOR_ROLL:
            raise RuleError("You must move a token before rolling again.")

        dice = int(self._dice_roller())
        if dice < 1 or dice > 6:
            raise RuleError(f"Invalid dice roll generated: {dice}")

        self.last_dice = dice
        self.move_sequence += 1
        player.turns_taken += 1
        events: list[GameEvent] = [
            GameEvent(
                event_type=MoveEventType.DICE_ROLLED,
                player_id=player.player_id,
                color=player.color.value,
                dice_value=dice,
            )
        ]

        if dice == 6:
            player.sixes_rolled += 1
            self.consecutive_sixes += 1
            if self.forfeit_on_three_sixes and self.consecutive_sixes >= 3:
                events.append(
                    GameEvent(
                        event_type=MoveEventType.THREE_SIXES_FORFEIT,
                        player_id=player.player_id,
                        color=player.color.value,
                        dice_value=dice,
                    )
                )
                self.consecutive_sixes = 0
                self.legal_token_ids = []
                self._advance_turn()
                self.last_events = events
                return dice, events
        else:
            self.consecutive_sixes = 0

        legal = self.get_legal_moves(player, dice)
        if not legal:
            events.append(
                GameEvent(
                    event_type=MoveEventType.NO_LEGAL_MOVES,
                    player_id=player.player_id,
                    color=player.color.value,
                    dice_value=dice,
                )
            )
            self.legal_token_ids = []
            self.consecutive_sixes = 0
            self._advance_turn()
        else:
            self.legal_token_ids = legal
            self.phase = TurnPhase.WAITING_FOR_MOVE

        self.last_events = events
        return dice, events

    def move_token(self, player_id: str, token_id: int) -> list[GameEvent]:
        """Move the selected token for the active player according to last_dice."""
        if self.is_game_over:
            raise RuleError("Game is already finished.")
        player = self.current_player
        if player.player_id != player_id:
            raise RuleError("It is not your turn.")
        if self.phase != TurnPhase.WAITING_FOR_MOVE or self.last_dice is None:
            raise RuleError("Roll the dice before moving a token.")
        if token_id not in self.legal_token_ids:
            raise RuleError(f"Token {token_id} cannot legally move with dice {self.last_dice}.")

        dice = self.last_dice
        token = next((t for t in player.tokens if t.token_id == token_id), None)
        if token is None:
            raise RuleError(f"Invalid token id: {token_id}")

        self.move_sequence += 1
        events: list[GameEvent] = []
        from_step = token.step
        extra_turn = dice == 6
        captured_any = False
        finished_token_now = False

        if token.is_in_base:
            token.step = 0
            track_idx = token.to_track_index(player.color)
            events.append(
                GameEvent(
                    event_type=MoveEventType.TOKEN_LEFT_BASE,
                    player_id=player.player_id,
                    color=player.color.value,
                    token_id=token.token_id,
                    from_step=from_step,
                    to_step=token.step,
                    dice_value=dice,
                    track_index=track_idx,
                )
            )
        else:
            target_step = token.step + dice
            token.step = target_step
            track_idx = token.to_track_index(player.color)
            events.append(
                GameEvent(
                    event_type=MoveEventType.TOKEN_MOVED,
                    player_id=player.player_id,
                    color=player.color.value,
                    token_id=token.token_id,
                    from_step=from_step,
                    to_step=token.step,
                    dice_value=dice,
                    track_index=track_idx,
                )
            )

            if from_step < HOME_LANE_ENTRY_STEP <= target_step < FINISH_STEP:
                events.append(
                    GameEvent(
                        event_type=MoveEventType.ENTERED_HOME_LANE,
                        player_id=player.player_id,
                        color=player.color.value,
                        token_id=token.token_id,
                        from_step=from_step,
                        to_step=token.step,
                    )
                )

            if target_step == FINISH_STEP:
                finished_token_now = True
                extra_turn = True
                events.append(
                    GameEvent(
                        event_type=MoveEventType.TOKEN_FINISHED,
                        player_id=player.player_id,
                        color=player.color.value,
                        token_id=token.token_id,
                        from_step=from_step,
                        to_step=FINISH_STEP,
                    )
                )

        # Capture & safe-zone resolution on the common track.
        landed_track = token.to_track_index(player.color)
        if landed_track is not None:
            if landed_track in SAFE_TRACK_INDICES:
                events.append(
                    GameEvent(
                        event_type=MoveEventType.LANDED_SAFE,
                        player_id=player.player_id,
                        color=player.color.value,
                        token_id=token.token_id,
                        track_index=landed_track,
                    )
                )
            else:
                # Capture any opponent tokens on the exact same common-track cell.
                for opponent in self.players:
                    if opponent.player_id == player.player_id:
                        continue
                    for opp_token in opponent.tokens:
                        if opp_token.to_track_index(opponent.color) == landed_track:
                            opp_from = opp_token.step
                            opp_token.step = BASE_STEP
                            player.captures_made += 1
                            opponent.times_captured += 1
                            captured_any = True
                            extra_turn = True
                            events.append(
                                GameEvent(
                                    event_type=MoveEventType.TOKEN_CAPTURED,
                                    player_id=player.player_id,
                                    color=player.color.value,
                                    token_id=token.token_id,
                                    captured_player_id=opponent.player_id,
                                    captured_color=opponent.color.value,
                                    captured_token_id=opp_token.token_id,
                                    from_step=opp_from,
                                    to_step=BASE_STEP,
                                    track_index=landed_track,
                                )
                            )

        # Check player completion & game over.
        if player.has_finished and player.finish_rank is None:
            player.finish_rank = len(self.rankings) + 1
            self.rankings.append(player.player_id)
            events.append(
                GameEvent(
                    event_type=MoveEventType.PLAYER_FINISHED,
                    player_id=player.player_id,
                    color=player.color.value,
                    to_step=player.finish_rank,
                )
            )
            extra_turn = False

        active_players = [p for p in self.players if not p.has_finished]
        if len(active_players) <= 1:
            for remaining in active_players:
                remaining.finish_rank = len(self.rankings) + 1
                self.rankings.append(remaining.player_id)
            self.phase = TurnPhase.GAME_OVER
            self.legal_token_ids = []
            self.consecutive_sixes = 0
            events.append(
                GameEvent(
                    event_type=MoveEventType.GAME_OVER,
                    player_id=self.rankings[0],
                    color=self.get_player(self.rankings[0]).color.value,
                )
            )
            self.last_events = events
            return events

        self.legal_token_ids = []
        if extra_turn:
            self.phase = TurnPhase.WAITING_FOR_ROLL
            # Note: bonus turn from capture or finishing a token resets the 3-six counter
            # unless the roll itself was a 6.
            if (captured_any or finished_token_now) and dice != 6:
                self.consecutive_sixes = 0
            events.append(
                GameEvent(
                    event_type=MoveEventType.EXTRA_TURN,
                    player_id=player.player_id,
                    color=player.color.value,
                    dice_value=dice,
                )
            )
        else:
            self.consecutive_sixes = 0
            self._advance_turn()

        self.last_events = events
        return events

    def _advance_turn(self) -> None:
        n = len(self.players)
        for _ in range(n):
            self.current_turn_index = (self.current_turn_index + 1) % n
            if not self.players[self.current_turn_index].has_finished:
                break
        self.phase = TurnPhase.WAITING_FOR_ROLL
        self.turn_number += 1

    def force_skip_disconnected_turn(self, player_id: str) -> bool:
        """Skip turn if the disconnected player's grace timer expired (optional safeguard)."""
        if self.is_game_over or self.current_player.player_id != player_id:
            return False
        self.legal_token_ids = []
        self.consecutive_sixes = 0
        self._advance_turn()
        self.move_sequence += 1
        return True

    def snapshot(self) -> dict:
        """Return a JSON-serializable snapshot of the complete game state."""
        return {
            "phase": self.phase.value,
            "current_turn_player_id": self.current_player.player_id if not self.is_game_over else None,
            "current_turn_color": self.current_player.color.value if not self.is_game_over else None,
            "last_dice": self.last_dice,
            "consecutive_sixes": self.consecutive_sixes,
            "legal_token_ids": list(self.legal_token_ids),
            "rankings": list(self.rankings),
            "winner_id": self.winner_id,
            "move_sequence": self.move_sequence,
            "turn_number": self.turn_number,
            "forfeit_on_three_sixes": self.forfeit_on_three_sixes,
            "players": [
                {
                    "player_id": p.player_id,
                    "color": p.color.value,
                    "captures_made": p.captures_made,
                    "times_captured": p.times_captured,
                    "sixes_rolled": p.sixes_rolled,
                    "turns_taken": p.turns_taken,
                    "finished_count": p.finished_count,
                    "base_count": p.base_count,
                    "finish_rank": p.finish_rank,
                    "tokens": [
                        {
                            "token_id": t.token_id,
                            "step": t.step,
                            "track_index": t.to_track_index(p.color),
                        }
                        for t in p.tokens
                    ],
                }
                for p in self.players
            ],
            "last_events": [e.to_dict() for e in self.last_events],
        }
