"""Tkinter desktop GUI for Venue Finder — Pickup Squad Organizer.

Provides four tabs on top of the independent NAISA Python client:
1. Squads & Roster: locally saved recurring groups and member locations.
2. Game Night Planner: fairness, cost-split, crowd, and review-aware ranking
   with automatic fallback to GET /v1/venues/alternatives.
3. Scheduled Games & Favorites: client-owned outing invites and bookmarked courts.
4. Compare & Add Venue: side-by-side comparison and missing venue submission.

Authors: Vincent Lai, Gemini
"""

from __future__ import annotations

import argparse
import getpass
import os
import threading
import tkinter as tk
from datetime import date, timedelta
from tkinter import messagebox, simpledialog, ttk
from typing import Any, Callable
from uuid import uuid4

from .api import ApiError, NaisaApi
from .cli import DEFAULT_BASE_URL, MAX_CROWD_LOOKUPS, parse_point
from .config import Profile, load_profile, save_profile
from .planner import (
    CROWD_LEVELS,
    PREFERENCES,
    Filters,
    SquadPick,
    cost_per_player,
    rank_for_squad,
    summarize_alternative,
)
from .store import (
    FavoriteVenue,
    Player,
    ScheduledGame,
    Squad,
    Workspace,
    format_invite,
    load_workspace,
    save_workspace,
    squad_centroid,
)


def _tomorrow_iso() -> str:
    return (date.today() + timedelta(days=1)).isoformat()


def _create_tree(
    parent: tk.Widget,
    columns: list[tuple[str, str, int]],
    *,
    height: int = 8,
) -> ttk.Treeview:
    tree = ttk.Treeview(
        parent,
        columns=[col for col, _, _ in columns],
        show="headings",
        height=height,
        selectmode="browse",
    )
    for col, heading, width in columns:
        tree.heading(col, text=heading)
        tree.column(col, width=width, anchor=tk.W)
    scroll = ttk.Scrollbar(parent, orient=tk.VERTICAL, command=tree.yview)
    tree.configure(yscrollcommand=scroll.set)
    tree.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
    scroll.pack(side=tk.RIGHT, fill=tk.Y)
    return tree


class VenueFinderApp:
    """Desktop GUI for planning pickup games and managing local squads."""

    def __init__(
        self,
        root: tk.Tk,
        base_url: str = DEFAULT_BASE_URL,
        profile_name: str = "default",
        user_name: str = "player",
    ) -> None:
        self.root = root
        self.root.title("NAISA Venue Finder — Pickup Squad Organizer")
        self.root.geometry("1120x740")
        self.root.minsize(960, 620)

        self.base_url_var = tk.StringVar(value=base_url)
        self.profile_var = tk.StringVar(value=profile_name)
        self.user_var = tk.StringVar(value=user_name)
        self.status_var = tk.StringVar(value="Ready")
        self.key_badge_var = tk.StringVar()

        self.workspace: Workspace = load_workspace(profile_name)
        self.profile: Profile = load_profile(profile_name, base_url)
        self.last_picks: dict[int, SquadPick] = {}

        self._build_header()
        self.notebook = ttk.Notebook(self.root)
        self.notebook.pack(fill=tk.BOTH, expand=True, padx=10, pady=(4, 10))

        self._build_squads_tab()
        self._build_planner_tab()
        self._build_games_tab()
        self._build_compare_add_tab()

        self._sync_profile_badge()
        self._refresh_squad_views()
        self._refresh_games_and_favorites()

    # ----- Header & Connection -----

    def _build_header(self) -> None:
        bar = ttk.Frame(self.root, padding=(10, 8))
        bar.pack(fill=tk.X)

        ttk.Label(bar, text="Service URL:").grid(row=0, column=0, sticky=tk.W)
        ttk.Entry(bar, textvariable=self.base_url_var, width=42).grid(
            row=0, column=1, padx=(4, 10), sticky=tk.EW
        )
        ttk.Label(bar, text="Profile:").grid(row=0, column=2, sticky=tk.W)
        ttk.Entry(bar, textvariable=self.profile_var, width=12).grid(
            row=0, column=3, padx=4
        )
        ttk.Button(bar, text="Switch", command=self._switch_profile).grid(
            row=0, column=4, padx=(0, 10)
        )
        ttk.Label(bar, text="User:").grid(row=0, column=5, sticky=tk.W)
        ttk.Entry(bar, textvariable=self.user_var, width=14).grid(
            row=0, column=6, padx=(4, 10)
        )
        ttk.Button(bar, text="Health", command=self._check_health).grid(
            row=0, column=7, padx=2
        )
        ttk.Button(bar, text="API Key...", command=self._open_key_dialog).grid(
            row=0, column=8, padx=2
        )
        bar.columnconfigure(1, weight=1)

        info = ttk.Frame(self.root, padding=(10, 0, 10, 4))
        info.pack(fill=tk.X)
        ttk.Label(info, textvariable=self.key_badge_var).pack(side=tk.LEFT)
        ttk.Label(info, textvariable=self.status_var, foreground="#1f5a8a").pack(
            side=tk.RIGHT
        )

    def _current_api(self, *, require_key: bool = True) -> NaisaApi:
        url = self.base_url_var.get().strip() or DEFAULT_BASE_URL
        name = self.profile_var.get().strip() or "default"
        self.profile = load_profile(name, url)
        self._sync_profile_badge()
        if require_key and not self.profile.api_key:
            raise ValueError(
                f"Profile '{name}' has no API key for {url}. Click 'API Key...' first."
            )
        return NaisaApi(url, self.profile.api_key)

    def _sync_profile_badge(self) -> None:
        key = self.profile.api_key
        if key:
            cid = f"client {self.profile.client_id}" if self.profile.client_id else "key saved"
            self.key_badge_var.set(f"Instance '{self.profile.name}': {cid} ({key[:8]}...)")
        else:
            self.key_badge_var.set(f"Instance '{self.profile.name}': not registered")

    def _switch_profile(self) -> None:
        try:
            name = self.profile_var.get().strip() or "default"
            url = self.base_url_var.get().strip() or DEFAULT_BASE_URL
            self.workspace = load_workspace(name)
            self.profile = load_profile(name, url)
        except ValueError as error:
            messagebox.showerror("Invalid Profile", str(error), parent=self.root)
            return
        self._sync_profile_badge()
        self._refresh_squad_views()
        self._refresh_games_and_favorites()
        self.status_var.set(f"Loaded workspace for profile '{name}'")

    def _run_async(
        self,
        label: str,
        worker: Callable[[], Any],
        on_success: Callable[[Any], None],
    ) -> None:
        self.status_var.set(label)

        def target() -> None:
            try:
                result = worker()
            except (ApiError, ValueError) as error:
                self.root.after(0, lambda err=error: self._on_error(err))
                return
            except Exception as error:  # pragma: no cover - defensive UI guard
                self.root.after(0, lambda err=error: self._on_error(err))
                return
            self.root.after(0, lambda res=result: on_success(res))

        threading.Thread(target=target, daemon=True).start()

    def _on_error(self, error: Exception) -> None:
        self.status_var.set("Error")
        messagebox.showerror("NAISA Client Error", str(error), parent=self.root)

    def _check_health(self) -> None:
        try:
            api = self._current_api(require_key=False)
        except ValueError as error:
            messagebox.showerror("Invalid Profile", str(error), parent=self.root)
            return
        self._run_async(
            "Checking /v1/health...",
            api.health,
            lambda _: self._health_ok(api.base_url),
        )

    def _health_ok(self, url: str) -> None:
        self.status_var.set(f"Service up: {url}")
        messagebox.showinfo("Service Health", f"Service at {url} is reachable.", parent=self.root)

    def _open_key_dialog(self) -> None:
        dialog = tk.Toplevel(self.root)
        dialog.title("Instance API Key Setup")
        dialog.transient(self.root)
        dialog.grab_set()

        frame = ttk.Frame(dialog, padding=14)
        frame.pack(fill=tk.BOTH, expand=True)

        ttk.Label(
            frame,
            text="Register a new client (when key issuance is enabled)\n"
            "or paste an existing API key (for Cloud Run).",
        ).pack(anchor=tk.W, pady=(0, 8))

        key_var = tk.StringVar()
        ttk.Label(frame, text="Existing API key:").pack(anchor=tk.W)
        ttk.Entry(frame, textvariable=key_var, width=44, show="*").pack(
            fill=tk.X, pady=(2, 10)
        )

        btns = ttk.Frame(frame)
        btns.pack(fill=tk.X)

        def save_existing() -> None:
            key = key_var.get().strip()
            if not key:
                messagebox.showerror("Missing Key", "Enter an API key.", parent=dialog)
                return
            name = self.profile_var.get().strip() or "default"
            url = self.base_url_var.get().strip() or DEFAULT_BASE_URL
            prof = Profile(name=name, base_url=url, client_id=None, api_key=key)
            save_profile(prof)
            self.profile = prof
            self._sync_profile_badge()
            self.status_var.set(f"Saved existing key for '{name}'")
            dialog.destroy()

        def register_new() -> None:
            name = self.profile_var.get().strip() or "default"
            url = self.base_url_var.get().strip() or DEFAULT_BASE_URL
            api = NaisaApi(url)
            dialog.destroy()

            def do_register() -> Profile:
                data = api.register()
                prof = Profile(
                    name=name,
                    base_url=url,
                    client_id=data.get("id"),
                    api_key=data.get("apiKey"),
                )
                save_profile(prof)
                return prof

            def done(prof: Profile) -> None:
                self.profile = prof
                self._sync_profile_badge()
                self.status_var.set(f"Registered client {prof.client_id}")
                messagebox.showinfo(
                    "Registered",
                    f"Instance '{prof.name}' registered as client {prof.client_id}.",
                    parent=self.root,
                )

            self._run_async("Registering client...", do_register, done)

        ttk.Button(btns, text="Save Existing Key", command=save_existing).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(btns, text="Register New Key", command=register_new).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(btns, text="Cancel", command=dialog.destroy).pack(side=tk.RIGHT)

    # ----- Tab 1: Squads & Roster -----

    def _build_squads_tab(self) -> None:
        tab = ttk.Frame(self.notebook, padding=10)
        self.notebook.add(tab, text="1. Squads & Roster")

        left = ttk.LabelFrame(tab, text="Saved Squads", padding=8)
        left.pack(side=tk.LEFT, fill=tk.Y, padx=(0, 10))
        self.squad_listbox = tk.Listbox(left, width=26, height=18, exportselection=False)
        self.squad_listbox.pack(fill=tk.BOTH, expand=True)
        self.squad_listbox.bind("<<ListboxSelect>>", lambda _: self._on_squad_selected())

        lbtns = ttk.Frame(left)
        lbtns.pack(fill=tk.X, pady=(6, 0))
        ttk.Button(lbtns, text="New Squad", command=self._new_squad).pack(
            side=tk.LEFT, expand=True, fill=tk.X, padx=(0, 3)
        )
        ttk.Button(lbtns, text="Delete", command=self._delete_squad).pack(
            side=tk.LEFT, expand=True, fill=tk.X
        )

        right = ttk.Frame(tab)
        right.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)

        settings = ttk.LabelFrame(right, text="Squad Defaults", padding=8)
        settings.pack(fill=tk.X, pady=(0, 8))

        self.sq_name_var = tk.StringVar()
        self.sq_sport_var = tk.StringVar(value="3")
        self.sq_max_km_var = tk.StringVar(value="5.0")
        self.sq_budget_var = tk.StringVar(value="100.0")
        self.sq_pref_var = tk.StringVar(value="balanced")
        self.sq_crowd_var = tk.StringVar(value="ANY")
        self.sq_indoor_var = tk.BooleanVar(value=False)
        self.sq_lit_var = tk.BooleanVar(value=False)

        ttk.Label(settings, text="Squad name:").grid(row=0, column=0, sticky=tk.W)
        ttk.Entry(settings, textvariable=self.sq_name_var, width=24).grid(
            row=0, column=1, padx=4, sticky=tk.W
        )
        ttk.Label(settings, text="Sport ID:").grid(row=0, column=2, sticky=tk.W)
        ttk.Entry(settings, textvariable=self.sq_sport_var, width=8).grid(
            row=0, column=3, padx=4, sticky=tk.W
        )
        ttk.Label(settings, text="Max km:").grid(row=0, column=4, sticky=tk.W)
        ttk.Entry(settings, textvariable=self.sq_max_km_var, width=8).grid(
            row=0, column=5, padx=4, sticky=tk.W
        )

        ttk.Label(settings, text="Budget ($/h):").grid(row=1, column=0, sticky=tk.W, pady=(6, 0))
        ttk.Entry(settings, textvariable=self.sq_budget_var, width=10).grid(
            row=1, column=1, padx=4, pady=(6, 0), sticky=tk.W
        )
        ttk.Label(settings, text="Preference:").grid(row=1, column=2, sticky=tk.W, pady=(6, 0))
        ttk.Combobox(
            settings,
            textvariable=self.sq_pref_var,
            values=sorted(PREFERENCES),
            state="readonly",
            width=10,
        ).grid(row=1, column=3, padx=4, pady=(6, 0), sticky=tk.W)
        ttk.Label(settings, text="Max crowd:").grid(row=1, column=4, sticky=tk.W, pady=(6, 0))
        ttk.Combobox(
            settings,
            textvariable=self.sq_crowd_var,
            values=["ANY", *CROWD_LEVELS],
            state="readonly",
            width=10,
        ).grid(row=1, column=5, padx=4, pady=(6, 0), sticky=tk.W)

        flags = ttk.Frame(settings)
        flags.grid(row=2, column=0, columnspan=6, sticky=tk.W, pady=(6, 0))
        ttk.Checkbutton(flags, text="Indoor only", variable=self.sq_indoor_var).pack(
            side=tk.LEFT, padx=(0, 12)
        )
        ttk.Checkbutton(flags, text="Lights only", variable=self.sq_lit_var).pack(
            side=tk.LEFT, padx=(0, 18)
        )
        ttk.Button(flags, text="Save Squad", command=self._save_squad).pack(side=tk.LEFT)

        roster_box = ttk.LabelFrame(right, text="Player Roster Locations", padding=8)
        roster_box.pack(fill=tk.BOTH, expand=True)

        tree_wrap = ttk.Frame(roster_box)
        tree_wrap.pack(fill=tk.BOTH, expand=True)
        self.player_tree = _create_tree(
            tree_wrap,
            [("name", "Player", 180), ("lat", "Latitude", 140), ("lon", "Longitude", 140)],
            height=9,
        )

        add_bar = ttk.Frame(roster_box)
        add_bar.pack(fill=tk.X, pady=(8, 0))
        self.pl_name_var = tk.StringVar()
        self.pl_lat_var = tk.StringVar(value="40.8075")
        self.pl_lon_var = tk.StringVar(value="-73.9626")

        ttk.Label(add_bar, text="Player:").pack(side=tk.LEFT)
        ttk.Entry(add_bar, textvariable=self.pl_name_var, width=16).pack(
            side=tk.LEFT, padx=4
        )
        ttk.Label(add_bar, text="Lat:").pack(side=tk.LEFT)
        ttk.Entry(add_bar, textvariable=self.pl_lat_var, width=11).pack(
            side=tk.LEFT, padx=4
        )
        ttk.Label(add_bar, text="Lon:").pack(side=tk.LEFT)
        ttk.Entry(add_bar, textvariable=self.pl_lon_var, width=11).pack(
            side=tk.LEFT, padx=4
        )
        ttk.Button(add_bar, text="Add Player", command=self._add_player).pack(
            side=tk.LEFT, padx=4
        )
        ttk.Button(add_bar, text="Remove Selected", command=self._remove_player).pack(
            side=tk.RIGHT
        )

    def _selected_squad_index(self) -> int | None:
        sel = self.squad_listbox.curselection()
        return int(sel[0]) if sel else None

    def _current_squad(self) -> Squad | None:
        idx = self._selected_squad_index()
        if idx is None or idx >= len(self.workspace.squads):
            return None
        return self.workspace.squads[idx]

    def _refresh_squad_views(self, select_idx: int = 0) -> None:
        self.squad_listbox.delete(0, tk.END)
        names: list[str] = []
        for squad in self.workspace.squads:
            self.squad_listbox.insert(tk.END, f"{squad.name} ({len(squad.players)})")
            names.append(squad.name)
        self.planner_squad_combo["values"] = names
        if self.workspace.squads:
            idx = min(select_idx, len(self.workspace.squads) - 1)
            self.squad_listbox.selection_set(idx)
            self.planner_squad_var.set(self.workspace.squads[idx].name)
            self._on_squad_selected()
        else:
            self.planner_squad_var.set("")
            self._clear_player_tree()

    def _on_squad_selected(self) -> None:
        squad = self._current_squad()
        if not squad:
            return
        self.sq_name_var.set(squad.name)
        self.sq_sport_var.set(str(squad.sport_id))
        self.sq_max_km_var.set(str(squad.max_km))
        self.sq_budget_var.set(str(squad.budget))
        self.sq_pref_var.set(squad.preference)
        self.sq_crowd_var.set(squad.max_crowd or "ANY")
        self.sq_indoor_var.set(squad.indoor_only)
        self.sq_lit_var.set(squad.lit_only)
        self.planner_squad_var.set(squad.name)

        self._clear_player_tree()
        for player in squad.players:
            self.player_tree.insert(
                "", tk.END, values=(player.name, f"{player.latitude:.5f}", f"{player.longitude:.5f}")
            )

    def _clear_player_tree(self) -> None:
        for item in self.player_tree.get_children():
            self.player_tree.delete(item)

    def _persist_workspace(self) -> None:
        name = self.profile_var.get().strip() or "default"
        save_workspace(name, self.workspace)

    def _new_squad(self) -> None:
        name = simpledialog.askstring("New Squad", "Squad name:", parent=self.root)
        if not name or not name.strip():
            return
        self.workspace.squads.append(Squad(name=name.strip()))
        self._persist_workspace()
        self._refresh_squad_views(len(self.workspace.squads) - 1)

    def _delete_squad(self) -> None:
        idx = self._selected_squad_index()
        if idx is None:
            return
        squad = self.workspace.squads.pop(idx)
        self._persist_workspace()
        self._refresh_squad_views(max(0, idx - 1))
        self.status_var.set(f"Deleted squad '{squad.name}'")

    def _save_squad(self) -> None:
        squad = self._current_squad()
        if not squad:
            return
        try:
            squad.name = self.sq_name_var.get().strip() or squad.name
            squad.sport_id = int(self.sq_sport_var.get())
            squad.max_km = float(self.sq_max_km_var.get())
            squad.budget = float(self.sq_budget_var.get())
        except ValueError:
            messagebox.showerror(
                "Invalid Values", "Sport ID must be an integer; Max km and Budget must be numeric.",
                parent=self.root,
            )
            return
        squad.preference = self.sq_pref_var.get()
        crowd_val = self.sq_crowd_var.get()
        squad.max_crowd = None if crowd_val == "ANY" else crowd_val
        squad.indoor_only = self.sq_indoor_var.get()
        squad.lit_only = self.sq_lit_var.get()
        self._persist_workspace()
        idx = self._selected_squad_index() or 0
        self._refresh_squad_views(idx)
        self.status_var.set(f"Saved squad '{squad.name}'")

    def _add_player(self) -> None:
        squad = self._current_squad()
        if not squad:
            messagebox.showwarning("No Squad", "Create or select a squad first.", parent=self.root)
            return
        pname = self.pl_name_var.get().strip()
        if not pname:
            messagebox.showerror("Invalid Player", "Enter a player name.", parent=self.root)
            return
        try:
            lat = float(self.pl_lat_var.get())
            lon = float(self.pl_lon_var.get())
        except ValueError:
            messagebox.showerror("Invalid Coordinates", "Enter numeric lat/lon.", parent=self.root)
            return
        squad.players.append(Player(pname, lat, lon))
        self.pl_name_var.set("")
        self._persist_workspace()
        self._refresh_squad_views(self._selected_squad_index() or 0)

    def _remove_player(self) -> None:
        squad = self._current_squad()
        sel = self.player_tree.selection()
        if not squad or not sel:
            return
        pos = self.player_tree.index(sel[0])
        if 0 <= pos < len(squad.players):
            squad.players.pop(pos)
            self._persist_workspace()
            self._refresh_squad_views(self._selected_squad_index() or 0)

    # ----- Tab 2: Game Night Planner -----

    def _build_planner_tab(self) -> None:
        tab = ttk.Frame(self.notebook, padding=10)
        self.notebook.add(tab, text="2. Game Night Planner")

        controls = ttk.LabelFrame(tab, text="Outing Parameters", padding=8)
        controls.pack(fill=tk.X, pady=(0, 8))

        self.planner_squad_var = tk.StringVar()
        self.plan_date_var = tk.StringVar(value=_tomorrow_iso())
        self.plan_time_var = tk.StringVar(value="14:00")
        self.plan_duration_var = tk.StringVar(value="1.5")
        self.plan_top_var = tk.StringVar(value="8")
        self.plan_fallback_var = tk.BooleanVar(value=True)
        self.plan_allow_var = tk.StringVar(value="TIME,MAX_DISTANCE,BUDGET,DATE")

        ttk.Label(controls, text="Squad:").grid(row=0, column=0, sticky=tk.W)
        self.planner_squad_combo = ttk.Combobox(
            controls, textvariable=self.planner_squad_var, state="readonly", width=22
        )
        self.planner_squad_combo.grid(row=0, column=1, padx=4, sticky=tk.W)
        ttk.Label(controls, text="Date (YYYY-MM-DD):").grid(row=0, column=2, sticky=tk.W)
        ttk.Entry(controls, textvariable=self.plan_date_var, width=12).grid(
            row=0, column=3, padx=4
        )
        ttk.Label(controls, text="Time (HH:mm):").grid(row=0, column=4, sticky=tk.W)
        ttk.Entry(controls, textvariable=self.plan_time_var, width=8).grid(
            row=0, column=5, padx=4
        )
        ttk.Label(controls, text="Hours:").grid(row=0, column=6, sticky=tk.W)
        ttk.Entry(controls, textvariable=self.plan_duration_var, width=6).grid(
            row=0, column=7, padx=4
        )
        ttk.Label(controls, text="Top:").grid(row=0, column=8, sticky=tk.W)
        ttk.Entry(controls, textvariable=self.plan_top_var, width=4).grid(
            row=0, column=9, padx=4
        )

        row2 = ttk.Frame(controls)
        row2.grid(row=1, column=0, columnspan=10, sticky=tk.EW, pady=(6, 0))
        ttk.Checkbutton(
            row2,
            text="Auto-search alternatives if exact query finds no venues (allowedChanges):",
            variable=self.plan_fallback_var,
        ).pack(side=tk.LEFT)
        ttk.Entry(row2, textvariable=self.plan_allow_var, width=30).pack(
            side=tk.LEFT, padx=(6, 12)
        )
        ttk.Button(row2, text="Find & Rank Venues", command=self._run_planner).pack(
            side=tk.RIGHT
        )

        table_box = ttk.Frame(tab)
        table_box.pack(fill=tk.BOTH, expand=True)
        self.picks_tree = _create_tree(
            table_box,
            [
                ("id", "ID", 50),
                ("name", "Venue", 190),
                ("score", "Score", 65),
                ("split", "$/Player", 75),
                ("farthest", "Max km", 70),
                ("spread", "Spread", 70),
                ("crowd", "Crowd", 90),
                ("rating", "Rating", 85),
                ("reason", "Reason / Tradeoff", 340),
            ],
            height=11,
        )
        self.picks_tree.bind("<<TreeviewSelect>>", lambda _: self._preview_selected_pick())

        actions = ttk.Frame(tab, padding=(0, 6))
        actions.pack(fill=tk.X)
        ttk.Button(
            actions, text="Inspect Details & Reviews", command=self._inspect_selected_pick
        ).pack(side=tk.LEFT, padx=(0, 6))
        ttk.Button(
            actions, text="Bookmark Favorite", command=self._bookmark_selected_pick
        ).pack(side=tk.LEFT, padx=(0, 6))
        ttk.Button(
            actions, text="Schedule Pickup Game", command=self._schedule_selected_pick
        ).pack(side=tk.LEFT, padx=(0, 6))
        ttk.Button(
            actions, text="Report Crowd", command=self._report_crowd_selected_pick
        ).pack(side=tk.LEFT, padx=(0, 6))
        ttk.Button(
            actions, text="Leave Review", command=self._review_selected_pick
        ).pack(side=tk.LEFT)

        self.pick_detail_text = tk.Text(tab, height=6, wrap=tk.WORD, state=tk.DISABLED)
        self.pick_detail_text.pack(fill=tk.X, pady=(4, 0))

    def _find_squad_by_name(self, name: str) -> Squad | None:
        for squad in self.workspace.squads:
            if squad.name == name:
                return squad
        return None

    def _run_planner(self) -> None:
        squad = self._find_squad_by_name(self.planner_squad_var.get())
        if not squad:
            messagebox.showwarning("No Squad", "Select a squad first.", parent=self.root)
            return
        if not squad.players:
            messagebox.showwarning(
                "Empty Roster", "Add at least one player to the squad.", parent=self.root
            )
            return
        try:
            duration = float(self.plan_duration_var.get())
            top_n = max(1, int(self.plan_top_var.get()))
            api = self._current_api(require_key=True)
        except ValueError as error:
            messagebox.showerror("Invalid Input", str(error), parent=self.root)
            return

        date_str = self.plan_date_var.get().strip()
        time_str = self.plan_time_var.get().strip()
        allow_fallback = self.plan_fallback_var.get()
        allowed_changes = [
            part.strip().upper()
            for part in self.plan_allow_var.get().split(",")
            if part.strip()
        ]
        members = [(player.latitude, player.longitude) for player in squad.players]

        def work() -> tuple[list[SquadPick], bool]:
            venues = api.search_venues(
                members, squad.sport_id, date_str, time_str, squad.max_km, squad.budget
            )
            tradeoffs: dict[int, str] = {}
            used_alternatives = False
            if not venues and allow_fallback and allowed_changes:
                alts = api.search_alternatives(
                    members,
                    squad.sport_id,
                    date_str,
                    time_str,
                    squad.max_km,
                    allowed_changes,
                    squad.budget,
                )
                used_alternatives = bool(alts)
                venues = []
                for alt in alts:
                    result = alt.get("venueSearchResult")
                    if not result:
                        continue
                    vid = int(result["venueId"])
                    if vid not in tradeoffs:
                        venues.append(result)
                        tradeoffs[vid] = summarize_alternative(
                            alt, date_str, time_str, squad.max_km, squad.budget
                        )

            statuses: dict[int, dict[str, Any] | None] = {}
            reviews_by_venue: dict[int, list[dict[str, Any]] | None] = {}
            for venue in venues[:MAX_CROWD_LOOKUPS]:
                vid = int(venue["venueId"])
                statuses[vid] = api.get_crowd_status(vid, squad.sport_id)
                reviews_by_venue[vid] = api.get_reviews(vid)

            filters = Filters(squad.indoor_only, squad.lit_only, squad.max_crowd)
            picks = rank_for_squad(
                venues=venues,
                statuses=statuses,
                reviews_by_venue=reviews_by_venue,
                max_km=squad.max_km,
                filters=filters,
                player_count=len(squad.players),
                duration_hours=duration,
                preference=squad.preference,
                top_n=top_n,
                tradeoffs=tradeoffs,
            )
            return picks, used_alternatives

        self._run_async(
            "Searching venues, crowd status, and reviews...",
            work,
            self._show_planner_results,
        )

    def _show_planner_results(self, payload: tuple[list[SquadPick], bool]) -> None:
        picks, used_alternatives = payload
        for item in self.picks_tree.get_children():
            self.picks_tree.delete(item)
        self.last_picks = {}
        for pick in picks:
            self.last_picks[pick.venue_id] = pick
            rating_str = (
                f"{pick.average_rating:.1f} ({pick.review_count})"
                if pick.average_rating is not None
                else "none"
            )
            note = f"{pick.tradeoff} | {pick.reason}" if pick.tradeoff else pick.reason
            self.picks_tree.insert(
                "",
                tk.END,
                iid=str(pick.venue_id),
                values=(
                    pick.venue_id,
                    pick.name,
                    f"{pick.score:.3f}",
                    f"${pick.per_player_cost:.2f}",
                    f"{pick.farthest_km:.2f}",
                    f"{pick.fairness_spread_km:.2f}",
                    pick.crowd_level or "UNKNOWN",
                    rating_str,
                    note,
                ),
            )
        if not picks:
            self.status_var.set("No matching venues found")
            self._set_detail_text("No venues matched the squad constraints.")
        elif used_alternatives:
            self.status_var.set(f"Found {len(picks)} alternative venue suggestion(s)")
        else:
            self.status_var.set(f"Ranked {len(picks)} venue(s) for squad")

    def _selected_pick(self) -> SquadPick | None:
        sel = self.picks_tree.selection()
        if not sel:
            return None
        return self.last_picks.get(int(sel[0]))

    def _set_detail_text(self, text: str) -> None:
        self.pick_detail_text.configure(state=tk.NORMAL)
        self.pick_detail_text.delete("1.0", tk.END)
        self.pick_detail_text.insert("1.0", text)
        self.pick_detail_text.configure(state=tk.DISABLED)

    def _preview_selected_pick(self) -> None:
        pick = self._selected_pick()
        if not pick:
            return
        self._set_detail_text(
            f"{pick.name} (ID {pick.venue_id})\n"
            f"Summary: {pick.reason}\n"
            + (f"Tradeoff: {pick.tradeoff}\n" if pick.tradeoff else "")
            + f"Hourly Price: ${pick.hourly_price:.2f} | Average Member Distance: {pick.average_km:.2f} km"
        )

    def _inspect_selected_pick(self) -> None:
        pick = self._selected_pick()
        if not pick:
            return
        self._inspect_venue_by_id(pick.venue_id)

    def _inspect_venue_by_id(self, venue_id: int) -> None:
        try:
            api = self._current_api(require_key=True)
        except ValueError as error:
            messagebox.showerror("Not Registered", str(error), parent=self.root)
            return

        def work() -> tuple[dict[str, Any], list[dict[str, Any]]]:
            return api.get_venue(venue_id), api.get_reviews(venue_id)

        def done(res: tuple[dict[str, Any], list[dict[str, Any]]]) -> None:
            venue, reviews = res
            sports = ", ".join(
                f"{s.get('name')} (id={s.get('sportId')}, ${s.get('hourlyPrice')}/h)"
                for s in (venue.get("sports") or [])
            ) or "none listed"
            review_lines = [
                f"- [{r.get('rating')}/5] {r.get('comment') or ''}"
                for r in reviews[:5]
            ] or ["(no reviews yet)"]
            text = (
                f"{venue.get('name')} (ID {venue.get('venueId')}) — {venue.get('address')}\n"
                f"Timezone: {venue.get('timezone')} | Sports: {sports}\n"
                f"Recent Reviews ({len(reviews)} total):\n" + "\n".join(review_lines)
            )
            self._set_detail_text(text)
            self.status_var.set(f"Loaded details for venue {venue_id}")

        self._run_async(f"Loading venue {venue_id}...", work, done)

    def _bookmark_selected_pick(self) -> None:
        pick = self._selected_pick()
        if not pick:
            return
        if any(fav.venue_id == pick.venue_id for fav in self.workspace.favorites):
            messagebox.showinfo("Already Bookmarked", f"{pick.name} is already saved.", parent=self.root)
            return
        note = simpledialog.askstring(
            "Bookmark Note", f"Optional note for {pick.name}:", parent=self.root
        )
        self.workspace.favorites.append(
            FavoriteVenue(venue_id=pick.venue_id, name=pick.name, notes=(note or "").strip())
        )
        self._persist_workspace()
        self._refresh_games_and_favorites()
        self.status_var.set(f"Bookmarked {pick.name}")

    def _schedule_selected_pick(self) -> None:
        pick = self._selected_pick()
        squad = self._find_squad_by_name(self.planner_squad_var.get())
        if not pick or not squad:
            return
        try:
            duration = float(self.plan_duration_var.get())
        except ValueError:
            duration = 1.0
        notes = simpledialog.askstring(
            "Schedule Game", "Optional meetup note (court #, bring balls, etc.):", parent=self.root
        )
        game = ScheduledGame(
            game_id=uuid4().hex[:8],
            squad_name=squad.name,
            venue_id=pick.venue_id,
            venue_name=pick.name,
            sport_id=squad.sport_id,
            date=self.plan_date_var.get().strip(),
            time=self.plan_time_var.get().strip(),
            duration_hours=duration,
            players=[p.name for p in squad.players],
            hourly_price=pick.hourly_price,
            per_player_cost=cost_per_player(pick.hourly_price, len(squad.players), duration),
            notes=(notes or "").strip(),
        )
        self.workspace.games.append(game)
        self._persist_workspace()
        self._refresh_games_and_favorites()
        self.notebook.select(2)
        self.status_var.set(f"Scheduled {game.squad_name} at {game.venue_name}")

    def _report_crowd_selected_pick(self) -> None:
        pick = self._selected_pick()
        squad = self._find_squad_by_name(self.planner_squad_var.get())
        if pick:
            self._open_report_dialog(pick.venue_id, squad.sport_id if squad else None)

    def _review_selected_pick(self) -> None:
        pick = self._selected_pick()
        squad = self._find_squad_by_name(self.planner_squad_var.get())
        if pick:
            self._open_review_dialog(pick.venue_id, squad.sport_id if squad else None)

    # ----- Tab 3: Scheduled Games & Favorites -----

    def _build_games_tab(self) -> None:
        tab = ttk.Frame(self.notebook, padding=10)
        self.notebook.add(tab, text="3. Games & Favorites")

        games_box = ttk.LabelFrame(tab, text="Scheduled Pickup Games (Local)", padding=8)
        games_box.pack(fill=tk.BOTH, expand=True, pady=(0, 8))

        gwrap = ttk.Frame(games_box)
        gwrap.pack(fill=tk.BOTH, expand=True)
        self.games_tree = _create_tree(
            gwrap,
            [
                ("id", "Game", 75),
                ("squad", "Squad", 140),
                ("venue", "Venue", 210),
                ("when", "Date & Time", 150),
                ("hours", "Hours", 60),
                ("split", "$/Player", 80),
                ("notes", "Notes", 240),
            ],
            height=7,
        )

        gbtns = ttk.Frame(games_box)
        gbtns.pack(fill=tk.X, pady=(6, 0))
        ttk.Button(gbtns, text="Copy Invite", command=self._copy_game_invite).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(gbtns, text="Report Crowd", command=self._report_for_game).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(gbtns, text="Leave Review", command=self._review_for_game).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(gbtns, text="Delete Game", command=self._delete_game).pack(side=tk.RIGHT)

        fav_box = ttk.LabelFrame(tab, text="Bookmarked Favorite Venues", padding=8)
        fav_box.pack(fill=tk.BOTH, expand=True)

        fwrap = ttk.Frame(fav_box)
        fwrap.pack(fill=tk.BOTH, expand=True)
        self.fav_tree = _create_tree(
            fwrap,
            [
                ("id", "Venue ID", 80),
                ("name", "Venue", 240),
                ("crowd", "Live Crowd", 220),
                ("notes", "Notes", 340),
            ],
            height=6,
        )

        fbtns = ttk.Frame(fav_box)
        fbtns.pack(fill=tk.X, pady=(6, 0))
        ttk.Button(fbtns, text="Refresh Live Crowd", command=self._refresh_favorites_crowd).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(fbtns, text="View Reviews", command=self._view_favorite_reviews).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        ttk.Button(fbtns, text="Remove Favorite", command=self._remove_favorite).pack(
            side=tk.RIGHT
        )

    def _refresh_games_and_favorites(self) -> None:
        for item in self.games_tree.get_children():
            self.games_tree.delete(item)
        for game in self.workspace.games:
            self.games_tree.insert(
                "",
                tk.END,
                iid=game.game_id,
                values=(
                    game.game_id,
                    game.squad_name,
                    f"{game.venue_name} (#{game.venue_id})",
                    f"{game.date} {game.time}",
                    f"{game.duration_hours:g}",
                    f"${game.per_player_cost:.2f}",
                    game.notes,
                ),
            )

        for item in self.fav_tree.get_children():
            self.fav_tree.delete(item)
        for fav in self.workspace.favorites:
            self.fav_tree.insert(
                "",
                tk.END,
                iid=str(fav.venue_id),
                values=(fav.venue_id, fav.name, "click Refresh", fav.notes),
            )

    def _selected_game(self) -> ScheduledGame | None:
        sel = self.games_tree.selection()
        if not sel:
            return None
        gid = sel[0]
        return next((g for g in self.workspace.games if g.game_id == gid), None)

    def _copy_game_invite(self) -> None:
        game = self._selected_game()
        if not game:
            return
        invite = format_invite(game)
        self.root.clipboard_clear()
        self.root.clipboard_append(invite)
        messagebox.showinfo("Invite Copied to Clipboard", invite, parent=self.root)

    def _report_for_game(self) -> None:
        game = self._selected_game()
        if game:
            self._open_report_dialog(game.venue_id, game.sport_id)

    def _review_for_game(self) -> None:
        game = self._selected_game()
        if game:
            self._open_review_dialog(game.venue_id, game.sport_id)

    def _delete_game(self) -> None:
        game = self._selected_game()
        if not game:
            return
        self.workspace.games = [g for g in self.workspace.games if g.game_id != game.game_id]
        self._persist_workspace()
        self._refresh_games_and_favorites()

    def _refresh_favorites_crowd(self) -> None:
        if not self.workspace.favorites:
            return
        try:
            api = self._current_api(require_key=True)
        except ValueError as error:
            messagebox.showerror("Not Registered", str(error), parent=self.root)
            return
        fav_ids = [fav.venue_id for fav in self.workspace.favorites]

        def work() -> dict[int, dict[str, Any]]:
            return {vid: api.get_crowd_status(vid) for vid in fav_ids}

        def done(statuses: dict[int, dict[str, Any]]) -> None:
            for fav in self.workspace.favorites:
                status = statuses.get(fav.venue_id, {})
                summary = (
                    f"{status.get('crowdLevel') or 'UNKNOWN'} "
                    f"({status.get('reportCount', 0)} reports)"
                )
                if self.fav_tree.exists(str(fav.venue_id)):
                    self.fav_tree.set(str(fav.venue_id), "crowd", summary)
            self.status_var.set("Updated favorite crowd statuses")

        self._run_async("Refreshing favorites...", work, done)

    def _view_favorite_reviews(self) -> None:
        sel = self.fav_tree.selection()
        if not sel:
            return
        self._inspect_venue_by_id(int(sel[0]))
        self.notebook.select(1)

    def _remove_favorite(self) -> None:
        sel = self.fav_tree.selection()
        if not sel:
            return
        vid = int(sel[0])
        self.workspace.favorites = [f for f in self.workspace.favorites if f.venue_id != vid]
        self._persist_workspace()
        self._refresh_games_and_favorites()

    # ----- Shared Crowd Report & Review Dialogs -----

    def _open_report_dialog(self, venue_id: int, default_sport: int | None) -> None:
        dialog = tk.Toplevel(self.root)
        dialog.title(f"Report Crowd — Venue {venue_id}")
        dialog.transient(self.root)
        dialog.grab_set()

        frame = ttk.Frame(dialog, padding=14)
        frame.pack(fill=tk.BOTH, expand=True)
        level_var = tk.StringVar(value="MODERATE")
        sport_var = tk.StringVar(value="" if default_sport is None else str(default_sport))

        ttk.Label(frame, text="Crowd level:").grid(row=0, column=0, sticky=tk.W)
        ttk.Combobox(
            frame, textvariable=level_var, values=CROWD_LEVELS, state="readonly", width=14
        ).grid(row=0, column=1, padx=6)
        ttk.Label(frame, text="Sport ID (optional):").grid(row=1, column=0, sticky=tk.W, pady=6)
        ttk.Entry(frame, textvariable=sport_var, width=16).grid(row=1, column=1, padx=6, pady=6)

        def submit() -> None:
            try:
                api = self._current_api(require_key=True)
                sport_text = sport_var.get().strip()
                sport_id = int(sport_text) if sport_text else None
            except ValueError as error:
                messagebox.showerror("Invalid Input", str(error), parent=dialog)
                return
            user = self.user_var.get().strip() or getpass.getuser()
            dialog.destroy()
            self._run_async(
                "Submitting crowd report...",
                lambda: api.report_crowd(venue_id, user, level_var.get(), sport_id),
                lambda res: messagebox.showinfo(
                    "Crowd Report Saved",
                    f"Saved report {res.get('id')} as '{user}' ({level_var.get()}).",
                    parent=self.root,
                ),
            )

        ttk.Button(frame, text="Submit Report", command=submit).grid(
            row=2, column=0, columnspan=2, pady=(8, 0)
        )

    def _open_review_dialog(self, venue_id: int, default_sport: int | None) -> None:
        dialog = tk.Toplevel(self.root)
        dialog.title(f"Review Venue {venue_id}")
        dialog.transient(self.root)
        dialog.grab_set()

        frame = ttk.Frame(dialog, padding=14)
        frame.pack(fill=tk.BOTH, expand=True)
        rating_var = tk.StringVar(value="5")
        sport_var = tk.StringVar(value="" if default_sport is None else str(default_sport))
        comment_var = tk.StringVar(value="Great courts.")

        ttk.Label(frame, text="Rating (1-5):").grid(row=0, column=0, sticky=tk.W)
        ttk.Combobox(
            frame, textvariable=rating_var, values=["1", "2", "3", "4", "5"], state="readonly", width=6
        ).grid(row=0, column=1, sticky=tk.W, padx=6)
        ttk.Label(frame, text="Sport ID (optional):").grid(row=1, column=0, sticky=tk.W, pady=6)
        ttk.Entry(frame, textvariable=sport_var, width=12).grid(
            row=1, column=1, sticky=tk.W, padx=6, pady=6
        )
        ttk.Label(frame, text="Comment:").grid(row=2, column=0, sticky=tk.W)
        ttk.Entry(frame, textvariable=comment_var, width=36).grid(row=2, column=1, padx=6)

        def submit() -> None:
            try:
                api = self._current_api(require_key=True)
                rating = int(rating_var.get())
                sport_text = sport_var.get().strip()
                sport_id = int(sport_text) if sport_text else None
                comment = comment_var.get().strip()
                if not comment:
                    raise ValueError("Comment is required.")
            except ValueError as error:
                messagebox.showerror("Invalid Input", str(error), parent=dialog)
                return
            user = self.user_var.get().strip() or getpass.getuser()
            dialog.destroy()
            self._run_async(
                "Submitting review...",
                lambda: api.rate_venue(venue_id, user, rating, comment, sport_id),
                lambda res: messagebox.showinfo(
                    "Review Saved",
                    f"Saved review {res.get('id')} for venue {venue_id} as '{user}'.",
                    parent=self.root,
                ),
            )

        ttk.Button(frame, text="Save Review", command=submit).grid(
            row=3, column=0, columnspan=2, pady=(8, 0)
        )

    # ----- Tab 4: Compare & Add Venue -----

    def _build_compare_add_tab(self) -> None:
        tab = ttk.Frame(self.notebook, padding=10)
        self.notebook.add(tab, text="4. Compare & Add Venue")

        cmp_box = ttk.LabelFrame(tab, text="Compare 2-5 Venues", padding=8)
        cmp_box.pack(fill=tk.BOTH, expand=True, pady=(0, 8))

        cbar = ttk.Frame(cmp_box)
        cbar.pack(fill=tk.X, pady=(0, 6))
        self.cmp_ids_var = tk.StringVar(value="2,7,18")
        self.cmp_sport_var = tk.StringVar(value="3")
        self.cmp_at_var = tk.StringVar(value="40.8075,-73.9626")

        ttk.Label(cbar, text="Venue IDs (comma-sep):").pack(side=tk.LEFT)
        ttk.Entry(cbar, textvariable=self.cmp_ids_var, width=16).pack(side=tk.LEFT, padx=4)
        ttk.Label(cbar, text="Sport ID:").pack(side=tk.LEFT)
        ttk.Entry(cbar, textvariable=self.cmp_sport_var, width=6).pack(side=tk.LEFT, padx=4)
        ttk.Label(cbar, text="From LAT,LON:").pack(side=tk.LEFT)
        ttk.Entry(cbar, textvariable=self.cmp_at_var, width=20).pack(side=tk.LEFT, padx=4)
        ttk.Button(cbar, text="Use Squad Midpoint", command=self._fill_centroid).pack(
            side=tk.LEFT, padx=4
        )
        ttk.Button(cbar, text="Compare", command=self._run_compare).pack(side=tk.RIGHT)

        cwrap = ttk.Frame(cmp_box)
        cwrap.pack(fill=tk.BOTH, expand=True)
        self.cmp_tree = _create_tree(
            cwrap,
            [
                ("id", "ID", 60),
                ("name", "Venue", 220),
                ("km", "Dist (km)", 90),
                ("price", "$/Hour", 90),
                ("indoor", "Indoor", 80),
                ("open", "Open Now", 90),
                ("crowd", "Crowd", 120),
            ],
            height=6,
        )
        self.cmp_summary_var = tk.StringVar()
        ttk.Label(cmp_box, textvariable=self.cmp_summary_var).pack(anchor=tk.W, pady=(4, 0))

        add_box = ttk.LabelFrame(tab, text="Add Missing Venue (POST /v1/venues)", padding=8)
        add_box.pack(fill=tk.X)

        self.add_name_var = tk.StringVar()
        self.add_addr_var = tk.StringVar()
        self.add_lat_var = tk.StringVar(value="40.8075")
        self.add_lon_var = tk.StringVar(value="-73.9626")
        self.add_tz_var = tk.StringVar(value="America/New_York")
        self.add_sport_var = tk.StringVar()
        self.add_price_var = tk.StringVar()
        self.add_indoor_var = tk.StringVar(value="")
        self.add_lit_var = tk.StringVar(value="")
        self.add_bookmark_var = tk.BooleanVar(value=True)

        ttk.Label(add_box, text="Name:").grid(row=0, column=0, sticky=tk.W)
        ttk.Entry(add_box, textvariable=self.add_name_var, width=28).grid(row=0, column=1, padx=4)
        ttk.Label(add_box, text="Address:").grid(row=0, column=2, sticky=tk.W)
        ttk.Entry(add_box, textvariable=self.add_addr_var, width=38).grid(row=0, column=3, padx=4)

        ttk.Label(add_box, text="Lat:").grid(row=1, column=0, sticky=tk.W, pady=(6, 0))
        ttk.Entry(add_box, textvariable=self.add_lat_var, width=14).grid(
            row=1, column=1, padx=4, pady=(6, 0), sticky=tk.W
        )
        row2 = ttk.Frame(add_box)
        row2.grid(row=1, column=2, columnspan=2, sticky=tk.EW, pady=(6, 0))
        ttk.Label(row2, text="Lon:").pack(side=tk.LEFT)
        ttk.Entry(row2, textvariable=self.add_lon_var, width=12).pack(side=tk.LEFT, padx=4)
        ttk.Label(row2, text="Timezone:").pack(side=tk.LEFT)
        ttk.Entry(row2, textvariable=self.add_tz_var, width=18).pack(side=tk.LEFT, padx=4)

        row3 = ttk.Frame(add_box)
        row3.grid(row=2, column=0, columnspan=4, sticky=tk.EW, pady=(6, 0))
        ttk.Label(row3, text="Optional Sport ID:").pack(side=tk.LEFT)
        ttk.Entry(row3, textvariable=self.add_sport_var, width=6).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Label(row3, text="$/Hour:").pack(side=tk.LEFT)
        ttk.Entry(row3, textvariable=self.add_price_var, width=8).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Label(row3, text="Indoor:").pack(side=tk.LEFT)
        ttk.Combobox(
            row3, textvariable=self.add_indoor_var, values=["", "Yes", "No"], state="readonly", width=5
        ).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Label(row3, text="Lighting:").pack(side=tk.LEFT)
        ttk.Combobox(
            row3, textvariable=self.add_lit_var, values=["", "Yes", "No"], state="readonly", width=5
        ).pack(side=tk.LEFT, padx=(4, 8))
        ttk.Checkbutton(row3, text="Bookmark", variable=self.add_bookmark_var).pack(
            side=tk.LEFT, padx=8
        )
        ttk.Button(row3, text="Create Venue", command=self._submit_new_venue).pack(side=tk.RIGHT)

    def _fill_centroid(self) -> None:
        squad = self._current_squad()
        if not squad or not squad.players:
            return
        lat, lon = squad_centroid(squad)
        self.cmp_at_var.set(f"{lat},{lon}")

    def _run_compare(self) -> None:
        try:
            api = self._current_api(require_key=True)
            venue_ids = [
                int(part.strip())
                for part in self.cmp_ids_var.get().split(",")
                if part.strip()
            ]
            sport_id = int(self.cmp_sport_var.get())
            lat, lon = parse_point(self.cmp_at_var.get().strip())
        except Exception as error:
            messagebox.showerror("Invalid Input", str(error), parent=self.root)
            return

        def done(result: dict[str, Any]) -> None:
            for item in self.cmp_tree.get_children():
                self.cmp_tree.delete(item)
            for row in result.get("venueComparisonResponses") or []:
                self.cmp_tree.insert(
                    "",
                    tk.END,
                    values=(
                        row.get("venueId"),
                        row.get("name"),
                        row.get("distanceKm"),
                        row.get("hourlyPrice"),
                        row.get("isIndoor"),
                        row.get("openNow"),
                        row.get("crowdLevel"),
                    ),
                )
            self.cmp_summary_var.set(
                f"Nearest: {result.get('nearestVenueIds')} | "
                f"Cheapest: {result.get('cheapestVenueIds')} | "
                f"Least crowded: {result.get('leastCrowdedVenueIds')}"
            )
            self.status_var.set("Comparison updated")

        self._run_async(
            "Comparing venues...",
            lambda: api.compare_venues(venue_ids, sport_id, lat, lon),
            done,
        )

    def _submit_new_venue(self) -> None:
        try:
            api = self._current_api(require_key=True)
            name = self.add_name_var.get().strip()
            address = self.add_addr_var.get().strip()
            lat = float(self.add_lat_var.get())
            lon = float(self.add_lon_var.get())
            tz = self.add_tz_var.get().strip()
            if not name or not address or not tz:
                raise ValueError("Name, address, and timezone are required.")
            sport_text = self.add_sport_var.get().strip()
            price_text = self.add_price_var.get().strip()
            indoor_text = self.add_indoor_var.get().strip()
            lit_text = self.add_lit_var.get().strip()

            sport_id = int(sport_text) if sport_text else None
            hourly_price = float(price_text) if price_text else None
            is_indoor = None if not indoor_text else (indoor_text == "Yes")
            has_lighting = None if not lit_text else (lit_text == "Yes")

            if sport_id is not None and (hourly_price is None or is_indoor is None):
                raise ValueError(
                    "When Sport ID is set, $/Hour and Indoor (Yes/No) are also required."
                )
            if sport_id is None and any(
                val is not None for val in (hourly_price, is_indoor, has_lighting)
            ):
                raise ValueError(
                    "Enter a Sport ID when setting $/Hour, Indoor, or Lighting."
                )
        except ValueError as error:
            messagebox.showerror("Invalid Venue", str(error), parent=self.root)
            return

        bookmark = self.add_bookmark_var.get()

        def done(res: dict[str, Any]) -> None:
            vid = int(res["id"])
            if bookmark:
                self.workspace.favorites.append(FavoriteVenue(venue_id=vid, name=name))
                self._persist_workspace()
                self._refresh_games_and_favorites()
            self.status_var.set(f"Created venue {vid}")
            messagebox.showinfo("Venue Created", f"Created venue {name} (ID {vid}).", parent=self.root)

        self._run_async(
            "Creating venue...",
            lambda: api.create_venue(
                name,
                address,
                lat,
                lon,
                tz,
                sport_id=sport_id,
                hourly_price=hourly_price,
                is_indoor=is_indoor,
                has_lighting=has_lighting,
            ),
            done,
        )


def launch_gui(base_url: str, profile_name: str, user_name: str) -> None:
    """Starts the Tkinter main loop for Venue Finder."""
    root = tk.Tk()
    VenueFinderApp(root, base_url=base_url, profile_name=profile_name, user_name=user_name)
    root.mainloop()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="naisa-client-gui",
        description="Launch the NAISA Venue Finder Pickup Squad Organizer desktop GUI.",
    )
    parser.add_argument("--base-url", default=os.environ.get("NAISA_BASE_URL", DEFAULT_BASE_URL))
    parser.add_argument("--profile", default=os.environ.get("NAISA_CLIENT_PROFILE", "default"))
    parser.add_argument("--user", default=os.environ.get("NAISA_CLIENT_USER") or getpass.getuser())
    args = parser.parse_args(argv)
    launch_gui(args.base_url, args.profile, args.user)
    return 0


if __name__ == "__main__":  # pragma: no cover
    raise SystemExit(main())
