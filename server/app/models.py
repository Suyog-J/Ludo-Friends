"""ORM database models for players, rooms, memberships, and match history."""

from __future__ import annotations

from datetime import datetime, timezone

from sqlalchemy import DateTime, ForeignKey, Integer, String, Text, UniqueConstraint
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


class GuestUser(Base):
    __tablename__ = "guest_users"

    id: Mapped[str] = mapped_column(String(64), primary_key=True)
    nickname: Mapped[str] = mapped_column(String(32), nullable=False)
    avatar_id: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    token_hash: Mapped[str] = mapped_column(String(128), nullable=False)
    total_matches: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    wins: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    losses: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    tokens_captured: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    last_seen_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)


class GameRoom(Base):
    __tablename__ = "game_rooms"

    code: Mapped[str] = mapped_column(String(8), primary_key=True)
    host_player_id: Mapped[str] = mapped_column(String(64), ForeignKey("guest_users.id"), nullable=False)
    status: Mapped[str] = mapped_column(String(24), default="LOBBY", nullable=False)
    max_players: Mapped[int] = mapped_column(Integer, default=4, nullable=False)
    forfeit_on_three_sixes: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    state_json: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)

    members: Mapped[list["RoomMember"]] = relationship(
        back_populates="room", cascade="all, delete-orphan"
    )


class RoomMember(Base):
    __tablename__ = "room_members"
    __table_args__ = (UniqueConstraint("room_code", "player_id", name="uq_room_player"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    room_code: Mapped[str] = mapped_column(String(8), ForeignKey("game_rooms.code", ondelete="CASCADE"))
    player_id: Mapped[str] = mapped_column(String(64), ForeignKey("guest_users.id"))
    nickname: Mapped[str] = mapped_column(String(32), nullable=False)
    avatar_id: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    color: Mapped[str] = mapped_column(String(16), nullable=False)
    is_ready: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    joined_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    room: Mapped[GameRoom] = relationship(back_populates="members")


class MatchRecord(Base):
    __tablename__ = "match_records"

    id: Mapped[str] = mapped_column(String(64), primary_key=True)
    room_code: Mapped[str] = mapped_column(String(8), index=True, nullable=False)
    winner_player_id: Mapped[str | None] = mapped_column(String(64), nullable=True)
    player_count: Mapped[int] = mapped_column(Integer, nullable=False)
    turns_count: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    started_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    finished_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)

    results: Mapped[list["MatchResult"]] = relationship(
        back_populates="match", cascade="all, delete-orphan"
    )


class MatchResult(Base):
    __tablename__ = "match_results"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    match_id: Mapped[str] = mapped_column(String(64), ForeignKey("match_records.id", ondelete="CASCADE"))
    player_id: Mapped[str] = mapped_column(String(64), ForeignKey("guest_users.id"), index=True)
    nickname: Mapped[str] = mapped_column(String(32), nullable=False)
    color: Mapped[str] = mapped_column(String(16), nullable=False)
    rank: Mapped[int] = mapped_column(Integer, nullable=False)
    captures_made: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    sixes_rolled: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    finished_tokens: Mapped[int] = mapped_column(Integer, default=0, nullable=False)

    match: Mapped[MatchRecord] = relationship(back_populates="results")
