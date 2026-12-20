"""Initial database schema

Revision ID: 0001_initial
Revises:
Create Date: 2026-12-20
"""

from __future__ import annotations

from alembic import op
import sqlalchemy as sa

revision = "0001_initial"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "guest_users",
        sa.Column("id", sa.String(length=64), primary_key=True),
        sa.Column("nickname", sa.String(length=32), nullable=False),
        sa.Column("avatar_id", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("token_hash", sa.String(length=128), nullable=False),
        sa.Column("total_matches", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("wins", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("losses", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("tokens_captured", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("last_seen_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_table(
        "game_rooms",
        sa.Column("code", sa.String(length=8), primary_key=True),
        sa.Column("host_player_id", sa.String(length=64), sa.ForeignKey("guest_users.id"), nullable=False),
        sa.Column("status", sa.String(length=24), nullable=False, server_default="LOBBY"),
        sa.Column("max_players", sa.Integer(), nullable=False, server_default="4"),
        sa.Column("forfeit_on_three_sixes", sa.Integer(), nullable=False, server_default="1"),
        sa.Column("state_json", sa.Text(), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_table(
        "room_members",
        sa.Column("id", sa.Integer(), primary_key=True, autoincrement=True),
        sa.Column("room_code", sa.String(length=8), sa.ForeignKey("game_rooms.code", ondelete="CASCADE")),
        sa.Column("player_id", sa.String(length=64), sa.ForeignKey("guest_users.id")),
        sa.Column("nickname", sa.String(length=32), nullable=False),
        sa.Column("avatar_id", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("color", sa.String(length=16), nullable=False),
        sa.Column("is_ready", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("joined_at", sa.DateTime(timezone=True), nullable=True),
        sa.UniqueConstraint("room_code", "player_id", name="uq_room_player"),
    )
    op.create_table(
        "match_records",
        sa.Column("id", sa.String(length=64), primary_key=True),
        sa.Column("room_code", sa.String(length=8), nullable=False),
        sa.Column("winner_player_id", sa.String(length=64), nullable=True),
        sa.Column("player_count", sa.Integer(), nullable=False),
        sa.Column("turns_count", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("started_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("finished_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.create_index("ix_match_records_room_code", "match_records", ["room_code"])
    op.create_table(
        "match_results",
        sa.Column("id", sa.Integer(), primary_key=True, autoincrement=True),
        sa.Column("match_id", sa.String(length=64), sa.ForeignKey("match_records.id", ondelete="CASCADE")),
        sa.Column("player_id", sa.String(length=64), sa.ForeignKey("guest_users.id")),
        sa.Column("nickname", sa.String(length=32), nullable=False),
        sa.Column("color", sa.String(length=16), nullable=False),
        sa.Column("rank", sa.Integer(), nullable=False),
        sa.Column("captures_made", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("sixes_rolled", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("finished_tokens", sa.Integer(), nullable=False, server_default="0"),
    )
    op.create_index("ix_match_results_player_id", "match_results", ["player_id"])


def downgrade() -> None:
    op.drop_table("match_results")
    op.drop_table("match_records")
    op.drop_table("room_members")
    op.drop_table("game_rooms")
    op.drop_table("guest_users")
