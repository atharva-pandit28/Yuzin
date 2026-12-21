"""Task validation, duplicate prevention, recurrence, and NL reference resolution."""

from __future__ import annotations

import calendar
import datetime
import re
from typing import Dict, List, Optional, Tuple

from .models import PersonalTask, TaskRecurrence

MAX_TITLE_LENGTH = 200
_DAY_MS = 24 * 60 * 60 * 1000


def normalize_title(raw: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9\s]", " ", (raw or "").strip().lower())
    return re.sub(r"\s+", " ", cleaned).strip()


def validate_task_title(raw: str) -> Tuple[bool, Optional[str]]:
    trimmed = (raw or "").strip()
    if not trimmed:
        return False, "Task title cannot be empty."
    if len(trimmed) > MAX_TITLE_LENGTH:
        return False, f"Task title exceeds maximum length of {MAX_TITLE_LENGTH}."
    return True, None


def _start_of_utc_day_ms(epoch_ms: int) -> int:
    dt = datetime.datetime.fromtimestamp(epoch_ms / 1000.0, tz=datetime.timezone.utc)
    start = datetime.datetime(dt.year, dt.month, dt.day, tzinfo=datetime.timezone.utc)
    return int(start.timestamp() * 1000)


def find_duplicate_task(
    owner_id: str,
    title: str,
    due_time_ms: Optional[int],
    existing_tasks: List[PersonalTask],
    idempotency_key: Optional[str] = None,
    seen_keys: Optional[Dict[str, int]] = None,
    now_ms: int = 0,
) -> Optional[PersonalTask]:
    norm = normalize_title(title)
    if not norm:
        return None
    if seen_keys and idempotency_key:
        seen_at = seen_keys.get(idempotency_key)
        if seen_at is not None and 0 <= (now_ms - seen_at) <= _DAY_MS:
            for t in existing_tasks:
                if t.owner_id == owner_id and t.is_active and normalize_title(t.title) == norm:
                    return t
    for t in existing_tasks:
        if t.owner_id != owner_id or not t.is_active:
            continue
        if normalize_title(t.title) != norm:
            continue
        if due_time_ms is not None and t.due_time_ms is not None:
            if _start_of_utc_day_ms(due_time_ms) == _start_of_utc_day_ms(t.due_time_ms):
                return t
        else:
            return t
    return None


def compute_next_recurrence_due_ms(
    current_due_ms: Optional[int],
    recurrence: TaskRecurrence,
    now_ms: int,
) -> Optional[int]:
    if recurrence == TaskRecurrence.NONE:
        return None
    anchor_ms = max(current_due_ms or now_ms, now_ms - 12 * 3600 * 1000)
    dt = datetime.datetime.fromtimestamp(anchor_ms / 1000.0, tz=datetime.timezone.utc)

    def advance(current: datetime.datetime) -> datetime.datetime:
        if recurrence == TaskRecurrence.DAILY:
            return current + datetime.timedelta(days=1)
        if recurrence == TaskRecurrence.WEEKDAYS:
            nxt = current + datetime.timedelta(days=1)
            while nxt.weekday() >= 5:
                nxt += datetime.timedelta(days=1)
            return nxt
        if recurrence == TaskRecurrence.WEEKLY:
            return current + datetime.timedelta(days=7)
        if recurrence == TaskRecurrence.MONTHLY:
            year = current.year + (1 if current.month == 12 else 0)
            month = 1 if current.month == 12 else current.month + 1
            day = min(current.day, calendar.monthrange(year, month)[1])
            return current.replace(year=year, month=month, day=day)
        return current

    nxt = advance(dt)
    while int(nxt.timestamp() * 1000) <= now_ms:
        nxt = advance(nxt)
    return int(nxt.timestamp() * 1000)


def resolve_task_references(
    query: str,
    owner_id: str,
    tasks: List[PersonalTask],
    last_listed_ids: Optional[List[str]] = None,
) -> List[PersonalTask]:
    owned = [t for t in tasks if t.owner_id == owner_id]
    ordered = (
        [t for tid in last_listed_ids for t in owned if t.task_id == tid]
        if last_listed_ids
        else [t for t in owned if t.is_active]
    )
    lower = (query or "").strip().lower()
    if not lower:
        return []

    first_n = re.search(r"\b(?:first|top)\s+(two|three|four|five|2|3|4|5)\b", lower)
    if first_n:
        mapping = {"two": 2, "three": 3, "four": 4, "five": 5}
        token = first_n.group(1)
        count = mapping.get(token) or int(token)
        return ordered[:count]

    if re.search(r"\b(?:first|1st)\b", lower):
        return ordered[:1]
    if re.search(r"\b(?:second|2nd)\b", lower):
        return ordered[1:2]
    if re.search(r"\b(?:third|3rd)\b", lower):
        return ordered[2:3]
    if re.search(r"\blast\b", lower):
        return ordered[-1:] if ordered else []

    cleaned = re.sub(r"\b(?:my|the|a|an|task|tasks|to-?do|item|one)\b", " ", lower)
    norm_q = normalize_title(cleaned)
    if not norm_q:
        return []

    for t in owned:
        if t.is_active and normalize_title(t.title) == norm_q:
            return [t]
    for t in owned:
        if t.is_active and norm_q in normalize_title(t.title):
            return [t]
    for t in owned:
        if norm_q in normalize_title(t.title):
            return [t]
    return []
