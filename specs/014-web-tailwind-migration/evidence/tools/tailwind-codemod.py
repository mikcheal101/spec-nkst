#!/usr/bin/env python3
"""One-shot codemod: legacy class tokens -> Tailwind utilities.

Hook classes from contracts/test-hooks.md are preserved verbatim as unstyled
markers; every other legacy token is replaced by the mapped utility string.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4] / "src" / "web" / "src"

M = {
    # ---------- page scaffolding ----------
    "page": "space-y-6",
    "page-header": "flex flex-wrap items-start justify-between gap-4",
    "page-title": "text-2xl font-semibold tracking-tight text-ink",
    "page-subtitle": "mt-1 text-sm text-ink-secondary",
    "subtitle-count": "font-medium text-accent-strong",
    "page-settings": "space-y-6",
    "dashboard": "space-y-6",
    "account-profile": "space-y-6",
    "onboarding": "mx-auto max-w-2xl space-y-6",
    "onboarding-steps": "flex flex-wrap items-center gap-2",
    "onboarding-summary": "rounded-card border border-line bg-surface p-5 shadow-card",
    "text-center": "text-center",
    "text-danger": "text-danger",
    "empty-state": "rounded-card border border-dashed border-line bg-surface p-10 text-center text-sm text-ink-muted",

    # ---------- cards / dashboard ----------
    "card": "rounded-card border border-line bg-surface p-5 shadow-card",
    "dashboard-cards": "grid gap-4 sm:grid-cols-2 xl:grid-cols-4",
    "stats-row": "grid gap-4 sm:grid-cols-2 xl:grid-cols-5",
    "verse-card": "rounded-card border border-accent/20 bg-accent/5 p-5 text-center",
    "verse-text": "text-base italic text-ink-secondary",
    "verse-ref": "mt-2 text-xs font-semibold text-ink-muted",
    "stat-card": "relative rounded-card border border-line bg-surface p-5 shadow-card",
    "stat-card-header": "flex items-center justify-between",
    "stat-card-icon": "flex h-10 w-10 items-center justify-center rounded-lg text-lg",
    "stat-card-value": "mt-3 text-3xl font-bold tabular-nums text-ink",
    "stat-card-label": "mt-1 text-xs font-medium uppercase tracking-wide text-ink-muted",
    "stat-card-unavailable": "text-sm font-medium text-warning",
    "green": "bg-success-surface text-success",
    "blue": "bg-info-surface text-info",
    "amber": "bg-warning-surface text-warning",
    "purple": "bg-purple-100 text-purple-700",
    "teal": "bg-teal-100 text-teal-700",

    # ---------- forms ----------
    "form-group": "flex flex-col gap-1.5",
    "form-label": "text-sm font-medium text-ink",
    "form-error": "text-xs font-medium text-danger",
    "form-hint": "text-xs text-ink-muted",
    "form-row": "grid gap-4 sm:grid-cols-2",
    "form-errors": "space-y-2",
    "required": "text-danger",
    "full": "sm:col-span-2",
    "mf-input": "w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25",
    "mf-label": "text-sm font-medium text-ink",
    "mf-field": "flex flex-col gap-1.5",
    "mf-grid": "grid gap-4 sm:grid-cols-2",
    "mf-section": "space-y-4 rounded-card border border-line bg-surface p-5 shadow-card",
    "mf-section-title": "text-base font-semibold text-ink",
    "mf-field-error": "text-xs font-medium text-danger",
    "mf-hint": "text-xs text-ink-muted",
    "mf-form": "space-y-5",
    "mf-toggle-wrap": "flex items-start justify-between gap-4",
    "mf-toggle": "relative inline-flex h-6 w-11 shrink-0 items-center rounded-pill bg-line-strong",
    "mf-toggle-slider": "inline-block h-4 w-4 translate-x-1 rounded-full bg-white transition-transform",
    "mf-toggle-label": "text-sm font-medium text-ink",
    "mf-toggle-hint": "text-xs text-ink-muted",
    "first-login-form": "space-y-4",

    # ---------- buttons ----------
    "btn": "inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium leading-tight transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-55",
    "btn-primary": "bg-accent text-on-accent hover:bg-accent-hover active:bg-accent-strong",
    "btn-secondary": "border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted",
    "btn-outline": "border-line-strong bg-transparent text-ink-secondary hover:border-ink-muted hover:bg-surface-muted",
    "btn-danger": "bg-danger text-ink-inverse hover:bg-danger/90",
    "btn-link": "border-transparent bg-transparent px-0 text-info underline-offset-2 hover:underline",
    "btn-full": "w-full",
    "btn-sm": "px-3 py-1.5 text-xs",
    "btn-create": "border-accent bg-accent text-on-accent shadow-sm hover:bg-accent-hover",
    "btn-icon": "inline-flex h-8 w-8 items-center justify-center rounded-md border border-line bg-surface text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink",
    "btn-icon-danger": "border-danger/30 text-danger hover:bg-danger-surface",
    "btn-icon-group": "flex items-center gap-1",
    "table-actions": "flex items-center gap-1",
    "table-action-btn": "inline-flex h-7 w-7 items-center justify-center rounded-md text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink",
    "close-btn": "inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink",

    # ---------- alerts ----------
    "alert": "rounded-md border px-4 py-3 text-sm leading-relaxed",
    "alert-error": "border-danger/25 bg-danger-surface text-danger",
    "alert-danger": "border-danger/25 bg-danger-surface text-danger",
    "alert-success": "border-success/25 bg-success-surface text-success",
    "alert-warning": "border-warning/25 bg-warning-surface text-warning",
    "alert-info": "border-info/25 bg-info-surface text-info",

    # ---------- badges / chips / tabs ----------
    "badge": "inline-flex items-center gap-1 rounded-pill px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap",
    "badge-secondary": "border border-line bg-surface-muted text-ink-secondary",
    "badge-success": "bg-success-surface text-success",
    "badge-warning": "bg-warning-surface text-warning",
    "badge-danger": "bg-danger-surface text-danger",
    "badge-primary": "bg-accent/10 text-accent-strong",
    "badge-priority": "bg-warning-surface text-warning",
    "role-badge": "inline-flex items-center rounded-pill border border-accent/20 bg-accent/10 px-2.5 py-0.5 text-[11px] font-semibold text-accent-strong whitespace-nowrap",
    "role-chip": "inline-flex items-center gap-1 rounded-pill bg-info-surface px-2.5 py-1 text-xs font-medium text-info",
    "role-chips": "flex flex-wrap items-center gap-2",
    "role-chip-view": "inline-flex items-center rounded-pill bg-surface-muted px-2.5 py-0.5 text-xs font-medium text-ink-secondary",
    "status-badge": "inline-flex items-center rounded-pill px-2.5 py-0.5 text-xs font-semibold",
    "status-active": "bg-success-surface text-success",
    "status-inactive": "bg-surface-muted text-ink-muted",
    "filter-tabs": "mb-4 flex flex-wrap gap-1.5",
    "filter-tab": "inline-flex items-center rounded-pill border border-line bg-surface px-3.5 py-1.5 text-xs font-medium text-ink-secondary transition-colors hover:border-accent hover:text-accent-strong",
    "active": "bg-accent text-on-accent",
    "tab": "inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted",
    "tabs": "flex flex-wrap gap-1 border-b border-line pb-2",
    "settings-tab": "inline-flex items-center rounded-md px-3 py-2 text-sm font-medium text-ink-secondary hover:bg-surface-muted",
    "is-active": "bg-accent/10 text-accent-strong",
    "is-inactive": "text-ink-muted",
    "seg-group": "inline-flex rounded-md border border-line bg-surface-muted p-0.5",
    "seg-btn": "rounded px-2.5 py-1 text-xs font-medium text-ink-secondary",
    "seg-low": "text-ink-secondary",
    "seg-normal": "text-ink-secondary",
    "seg-high": "text-warning",
    "seg-urgent": "text-danger",

    # ---------- tables ----------
    "data-table-wrapper": "overflow-x-auto rounded-card border border-line bg-surface shadow-card",
    "data-table": "w-full border-collapse text-sm",
    "table-loading": "p-8 text-center text-sm text-ink-muted",
    "table-empty": "p-8 text-center text-sm text-ink-muted",
    "premium-table-wrapper": "overflow-hidden rounded-card border border-line bg-surface shadow-card",
    "premium-table": "w-full border-collapse text-sm",
    "th-actions": "text-right",
    "td-actions": "text-right",
    "settings-th-actions": "text-right",
    "settings-td-actions": "text-right",
    "st-actions-th": "text-right",
    "st-actions-td": "text-right",
    "person-cell": "flex items-center gap-3",
    "person-avatar": "flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-accent to-info text-xs font-bold text-white",
    "person-info": "flex min-w-0 flex-col",
    "person-name": "truncate text-sm font-semibold text-ink",
    "person-email": "truncate text-xs text-ink-muted",
    "church-cell": "inline-flex items-center gap-1.5 text-xs text-ink-secondary",
    "gender-cell": "text-xs text-ink-secondary",
    "premium-empty": "rounded-card border border-line bg-surface p-12 text-center shadow-card",
    "premium-empty-icon": "mb-3 text-4xl opacity-25",
    "premium-loading": "flex justify-center p-12",
    "cell-truncate": "max-w-[16rem] truncate",
    "pagination": "flex flex-wrap items-center gap-1 pt-4",
    "pagination-right": "justify-end",
    "pagination-info": "ml-2 whitespace-nowrap text-xs text-ink-muted",
    "pagination-ellipsis": "px-2 text-xs text-ink-muted",
    "st-pagination": "flex flex-wrap items-center gap-1",
    "st-page-btn": "inline-flex h-8 min-w-8 items-center justify-center rounded-md border border-line px-2 text-xs font-semibold text-ink-secondary hover:bg-surface-muted",
    "st-page-btn--active": "border-accent bg-accent text-on-accent",
    "st-page-ellipsis": "px-2 text-xs text-ink-muted",
    "st-empty": "p-8 text-center text-sm text-ink-muted",
    "st-count": "text-xs text-ink-muted",
    "st-footer": "flex flex-wrap items-center justify-between gap-3 pt-4",
    "st-grid": "grid gap-3 sm:grid-cols-2 lg:grid-cols-3",
    "st-table": "w-full border-collapse text-sm",
    "st-scroll": "overflow-x-auto",
    "st-search": "relative",
    "st-search-input": "w-full rounded-md border border-line-strong bg-surface py-2 pl-3 pr-8 text-sm",
    "st-search-clear": "absolute right-2 top-1/2 -translate-y-1/2 text-ink-muted",

    # ---------- dialogs ----------
    "dialog-overlay": "fixed inset-0 z-50 flex items-center justify-center bg-ink/50 p-4",
    "dialog": "w-full max-w-lg rounded-card border border-line bg-surface p-6 shadow-overlay",
    "dialog-lg": "max-w-3xl",
    "dialog-actions": "mt-6 flex justify-end gap-2",
    "dialog-form": "space-y-4",
    "mf-overlay": "fixed inset-0 z-50 flex items-center justify-center bg-ink/60 p-4 backdrop-blur-sm",
    "mf-dialog": "flex max-h-[90vh] w-full max-w-3xl flex-col overflow-hidden rounded-card border border-line bg-surface shadow-overlay",
    "mf-header": "flex items-start justify-between gap-4 border-b border-line px-6 py-4",
    "mf-header-title": "text-lg font-semibold text-ink",
    "mf-header-text": "text-sm text-ink-secondary",
    "mf-header-sub": "text-xs text-ink-muted",
    "mf-header-icon": "flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong",
    "mf-close": "inline-flex h-8 w-8 items-center justify-center rounded-md text-ink-muted hover:bg-surface-muted hover:text-ink",
    "mf-body": "flex-1 overflow-y-auto px-6 py-5",
    "mf-footer": "flex items-center justify-end gap-2 border-t border-line px-6 py-4",
    "mf-btn": "inline-flex items-center justify-center gap-1.5 rounded-md border border-transparent px-4 py-2.5 text-sm font-medium",
    "mf-btn-cancel": "border-line-strong bg-surface text-ink-secondary hover:bg-surface-muted",
    "mf-btn-save": "bg-accent text-on-accent hover:bg-accent-hover",
    "modal-header": "flex items-start justify-between gap-4 border-b border-line px-6 py-4",
    "modal-header-icon": "flex h-10 w-10 items-center justify-center rounded-lg bg-accent/10 text-accent-strong",
    "modal-header-text": "text-sm text-ink-secondary",
    "modal-subtitle": "text-xs text-ink-muted",
    "modal-body": "space-y-4 px-6 py-5",
    "modal-footer": "flex justify-end gap-2 border-t border-line px-6 py-4",
    "announcement-dialog": "max-w-2xl",
    "view-block": "space-y-2",
    "view-text": "whitespace-pre-wrap text-sm text-ink-secondary",
    "view-meta": "text-xs text-ink-muted",

    # ---------- auth ----------
    "auth-page": "flex min-h-screen items-center justify-center bg-gradient-to-br from-brand-panel-from to-brand-panel-to p-4 sm:p-8",
    "auth-card": "w-full max-w-md rounded-card border border-line bg-surface p-8 shadow-overlay sm:p-10",
    "auth-header": "mb-6 text-center",
    "auth-cross": "mx-auto mb-3 flex h-10 w-10 items-center justify-center rounded-full bg-accent/10 text-accent-strong",
    "auth-logo": "text-2xl font-bold tracking-tight text-ink",
    "auth-subtitle": "mt-1 text-sm text-ink-secondary",
    "auth-title": "mb-6 text-center text-xl font-semibold text-ink",
    "auth-description": "mb-4 text-center text-sm text-ink-secondary",
    "auth-form": "flex flex-col gap-4",
    "auth-links": "text-right text-sm",
    "auth-footer-text": "mt-2 text-center text-sm text-ink-secondary",

    # ---------- shell ----------
    "layout": "flex min-h-screen bg-page",
    "sidebar": "fixed inset-y-0 left-0 z-40 flex w-64 flex-col bg-nav text-nav-text shadow-raised transition-transform lg:static lg:translate-x-0",
    "sidebar-overlay": "fixed inset-0 z-30 bg-ink/50 lg:hidden",
    "sidebar-brand": "border-b border-white/10 px-5 py-4",
    "sidebar-brand-top": "flex items-center gap-3",
    "sidebar-brand-icon": "flex h-9 w-9 items-center justify-center rounded-lg bg-accent text-on-accent",
    "sidebar-brand-text": "min-w-0",
    "sidebar-brand-name": "text-base font-semibold text-white",
    "sidebar-tiv-pattern": "mt-3 h-1 rounded-pill bg-gradient-to-r from-accent to-transparent",
    "sidebar-nav": "flex-1 space-y-1 overflow-y-auto px-3 py-4",
    "sidebar-section": "px-2 pb-1 pt-3 text-[11px] font-semibold uppercase tracking-wider text-nav-muted",
    "sidebar-item": "flex items-center gap-3 rounded-md px-3 py-2 text-sm font-medium text-nav-text transition-colors hover:bg-nav-hover hover:text-white",
    "sidebar-footer": "border-t border-white/10 p-3",
    "icon": "inline-flex w-5 shrink-0 items-center justify-center text-base",
    "main-wrapper": "flex min-w-0 flex-1 flex-col",
    "main-header": "sticky top-0 z-20 border-b border-line bg-surface/95 backdrop-blur",
    "main-header-inner": "flex h-16 items-center justify-between gap-4 px-4 sm:px-6",
    "header-left": "flex min-w-0 flex-1 items-center gap-3",
    "hamburger": "inline-flex h-9 w-9 flex-col items-center justify-center gap-1 rounded-md text-ink-secondary hover:bg-surface-muted lg:hidden",
    "header-search": "flex min-w-0 flex-1 items-center gap-2 text-ink-muted",
    "header-right": "flex items-center gap-2 sm:gap-3",
    "lang-select-btn": "relative flex items-center gap-1.5 rounded-md border border-line px-2 py-1.5 text-xs font-medium text-ink-secondary",
    "lang-icon": "text-ink-muted",
    "lang-code": "text-ink-muted",
    "lang-chevron": "text-ink-muted",
    "header-btn": "relative inline-flex h-9 w-9 items-center justify-center rounded-md text-ink-secondary hover:bg-surface-muted",
    "header-badge": "absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-danger",
    "header-user": "flex items-center gap-2 rounded-md px-1.5 py-1 hover:bg-surface-muted",
    "header-avatar": "flex h-8 w-8 items-center justify-center rounded-full bg-accent text-xs font-bold text-on-accent",
    "header-user-name": "hidden text-sm font-medium text-ink sm:inline",
    "main-content": "flex-1 p-4 sm:p-6",
    "language-switcher": "fixed right-4 top-4 z-50 flex items-center gap-1.5 rounded-md border border-line bg-surface/95 px-2 py-1.5 text-xs font-medium text-ink-secondary shadow-card",
    "global-search": "relative w-full max-w-md",
    "global-search-panel": "absolute left-0 right-0 top-full z-30 mt-2 overflow-hidden rounded-card border border-line bg-surface shadow-overlay",

    # ---------- church / detail ----------
    "church-card": "rounded-card border border-line bg-surface p-5 shadow-card transition-shadow hover:shadow-raised",
    "cd-page": "space-y-6",
    "cd-hero": "rounded-card border border-line bg-surface p-6 shadow-card",
    "cd-hero-top": "flex flex-wrap items-start justify-between gap-4",
    "cd-hero-avatar": "flex h-12 w-12 items-center justify-center rounded-full bg-accent/10 text-xl text-accent-strong",
    "cd-hero-title": "text-xl font-semibold text-ink",
    "cd-hero-badge": "inline-flex items-center rounded-pill bg-info-surface px-2.5 py-0.5 text-xs font-semibold text-info",
    "cd-hero-admin-badge": "inline-flex items-center rounded-pill bg-warning-surface px-2.5 py-0.5 text-xs font-semibold text-warning",
    "cd-hero-address": "text-sm text-ink-secondary",
    "cd-hero-meta": "mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4",
    "cd-hero-meta-item": "rounded-md bg-surface-muted px-3 py-2",
    "cd-hero-meta-label": "text-[11px] font-semibold uppercase tracking-wide text-ink-muted",
    "cd-hero-meta-value": "mt-0.5 text-sm font-medium text-ink",
    "cd-hero-actions": "flex flex-wrap gap-2",
    "cd-tables": "grid gap-4 lg:grid-cols-2",
    "cd-card": "rounded-card border border-line bg-surface shadow-card",
    "cd-card-header": "flex items-center justify-between gap-3 border-b border-line px-5 py-4",
    "cd-card-title": "text-base font-semibold text-ink",
    "cd-card-badge": "rounded-pill bg-surface-muted px-2 py-0.5 text-xs font-semibold text-ink-secondary",
    "cd-add-btn": "text-xs font-semibold text-accent-strong hover:underline",
    "cd-card-body": "p-5",
    "cd-card-chevron": "text-ink-muted",
    "cd-empty": "p-6 text-center text-sm text-ink-muted",
    "cd-breadcrumb": "flex flex-wrap items-center gap-2 text-xs text-ink-muted",
    "cd-breadcrumb-link": "text-info hover:underline",
    "cd-breadcrumb-sep": "text-line-strong",
    "cd-breadcrumb-current": "font-medium text-ink",
    "person-detail-grid": "grid gap-4 lg:grid-cols-3",
    "pd-grid": "grid gap-3 sm:grid-cols-2",
    "pd-grid-item": "rounded-md border border-line bg-surface-muted p-3",
    "pd-grid-icon": "mb-1 text-ink-muted",
    "crud-avatar-sm": "flex h-8 w-8 items-center justify-center rounded-full bg-accent/10 text-xs font-bold text-accent-strong",
    "crud-gender": "text-xs text-ink-secondary",

    # ---------- settings ----------
    "settings-panel": "rounded-card border border-line bg-surface shadow-card",
    "settings-panel-header": "border-b border-line px-5 py-4",
    "settings-panel-desc": "text-sm text-ink-secondary",
    "settings-table-wrap": "overflow-x-auto",
    "settings-table": "w-full border-collapse text-sm",
    "settings-user-cell": "flex items-center gap-2",
    "settings-user-avatar": "flex h-8 w-8 items-center justify-center rounded-full bg-accent/10 text-xs font-bold text-accent-strong",
    "settings-status": "text-xs font-medium text-ink-muted",
    "settings-cards": "grid gap-3 sm:grid-cols-2 lg:grid-cols-3",
    "settings-card": "rounded-card border border-line bg-surface p-4 shadow-card",
    "settings-card-head": "flex items-start justify-between gap-2",
    "settings-card-name": "text-sm font-semibold text-ink",
    "settings-card-desc": "mt-1 text-xs text-ink-secondary",
    "settings-card-actions": "mt-3 flex gap-2",
    "settings-card-locked": "mt-3 text-xs font-medium text-warning",
    "settings-tabs": "flex flex-wrap gap-1 border-b border-line pb-2",
    "tab-content": "pt-4",
    "settings-edit-form": "space-y-4",
    "settings-edit-fields": "grid gap-4 sm:grid-cols-2",
    "settings-edit-section": "space-y-3",
    "settings-edit-section-title": "text-sm font-semibold text-ink",
    "settings-edit-bar": "flex justify-end gap-2 pt-2",
    "settings-config-form": "space-y-4",
    "settings-config-bar": "flex justify-end gap-2",
    "settings-config-hint": "text-xs text-ink-muted",
    "perm-table-wrap": "overflow-x-auto",
    "perm-table": "w-full border-collapse text-sm",
    "perm-th-resource": "text-left",
    "perm-th-action": "text-center text-xs",
    "perm-td-resource": "font-medium text-ink",
    "perm-td-check": "text-center",
    "perm-cell-toggle": "relative inline-flex h-5 w-9 items-center rounded-pill bg-line-strong transition-colors",
    "perm-cell-track": "inline-block h-3.5 w-3.5 translate-x-1 rounded-full bg-white transition-transform",
    "perm-scroll": "max-h-96 overflow-y-auto",
    "role-perm-grid": "grid gap-3 sm:grid-cols-2 lg:grid-cols-3",
    "role-perm-col": "rounded-card border border-line bg-surface p-4",
    "role-perm-col-head": "mb-2 text-sm font-semibold text-ink",
    "role-perm-col-body": "space-y-1",
    "role-perm-item": "text-xs text-ink-secondary",

    # ---------- misc surfaces ----------
    "toolbar": "mb-4 flex flex-wrap items-center gap-3",
    "search-field": "relative min-w-[200px] max-w-sm flex-1",
    "search-clear": "absolute right-2 top-1/2 flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded-full bg-surface-muted text-ink-muted hover:bg-line",
    "sort-btn": "inline-flex items-center gap-1.5 whitespace-nowrap rounded-md border border-line bg-surface px-3 py-2 text-xs font-medium text-ink-secondary hover:bg-surface-muted",
    "notification-list": "space-y-2",
    "notification-item": "flex items-start justify-between gap-4 rounded-card border border-line bg-surface p-4 shadow-card",
    "unread": "border-accent/30 bg-accent/5",
    "notification-content": "min-w-0 space-y-1",
    "notification-title": "text-sm font-semibold text-ink",
    "notification-message": "text-sm text-ink-secondary",
    "notification-time": "text-xs text-ink-muted",
    "notification-dot": "mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full bg-accent",
    "credential-reveal": "rounded-card border border-warning/30 bg-warning-surface/50 p-4",
    "credential-reveal-fields": "mt-3 space-y-2",
    "credential-reveal-password": "font-mono text-sm text-ink",
    "credential-reveal-warning": "text-xs font-medium text-warning",
    "church-combobox": "relative",
    "church-combobox-chip": "inline-flex items-center gap-1 rounded-pill bg-accent/10 px-2 py-0.5 text-xs text-accent-strong",
    "church-combobox-listbox": "absolute z-30 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface shadow-overlay",
    "church-combobox-total": "px-3 py-1 text-xs text-ink-muted",
    "church-combobox-option": "cursor-pointer px-3 py-2 text-sm text-ink hover:bg-surface-muted",
    "church-combobox-end": "px-3 py-2 text-xs text-ink-muted",
    "assign-filters": "mb-4 space-y-3",
    "assign-filters-row": "flex flex-wrap gap-3",
    "assign-results-wrapper": "overflow-x-auto rounded-card border border-line bg-surface shadow-card",
    "assign-hint": "text-xs text-ink-muted",
    "assign-results-table": "w-full border-collapse text-sm",
    "error-boundary": "m-6 rounded-card border border-danger/25 bg-danger-surface p-6 text-danger",
    "skeleton": "animate-pulse rounded-md bg-surface-muted",
    "skeleton-circle": "rounded-full",
    "skeleton-card": "rounded-card border border-line bg-surface p-5 shadow-card",
    "skeleton-table": "w-full border-collapse",
    "loading-spinner": "inline-flex items-center justify-center",
    "spinner": "inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent",
    "loading-screen": "flex min-h-screen items-center justify-center bg-page px-4 text-lg text-ink-secondary",
    "mf-spinner": "inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent",
    "searchable-select": "relative",
    "searchable-select-input": "w-full rounded-md border border-line-strong bg-surface px-3 py-2.5 pr-8 text-sm text-ink placeholder:text-ink-muted focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25",
    "searchable-select-clear": "absolute right-2 top-1/2 flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded-full bg-surface-muted text-ink-muted hover:bg-line",
    "searchable-select-dropdown": "absolute z-30 mt-1 max-h-60 w-full overflow-y-auto rounded-md border border-line bg-surface shadow-overlay",
    "searchable-select-empty": "px-3 py-2 text-sm text-ink-muted",
    "searchable-select-option": "cursor-pointer px-3 py-2 text-sm text-ink hover:bg-surface-muted",
    "selected": "bg-accent/10 text-accent-strong",
    "clickable": "cursor-pointer",
    "disabled": "cursor-not-allowed opacity-55",
    "badge-": "",
    "seg-": "",
    "sidebar-open": "",
}

HOOK_PREFIXES = ("settings-", "cd-", "announcement-", "perm-", "skeleton")
HOOK_EXACT = {
    "mf-input", "mf-dialog", "mf-header", "mf-footer", "mf-body", "mf-field",
    "mf-label", "mf-btn", "mf-btn-save", "mf-btn-cancel", "mf-close", "mf-overlay",
    "mf-spinner",
    "church-card", "church-card--highlight",
    "stat-card", "stat-card-label", "stat-card-value", "stat-card-unavailable",
    "auth-form", "spinner", "alert-error", "alert-danger", "text-danger",
    "loading-spinner", "skeleton", "loading-screen",
}


def is_hook(token: str) -> bool:
    return token in HOOK_EXACT or token.startswith(HOOK_PREFIXES)


def convert_tokens(raw: str) -> str:
    out: list[str] = []
    for token in raw.split():
        mapped = M.get(token)
        if mapped is None:
            # unknown token: keep it so we can see it in the report
            out.append(token)
        elif mapped:
            out.append(mapped)
        if is_hook(token) and token not in out:
            out.append(token)
    # de-duplicate while preserving order, split compound mapped strings
    seen: set[str] = set()
    flat: list[str] = []
    for chunk in out:
        for item in chunk.split():
            if item not in seen:
                seen.add(item)
                flat.append(item)
    return " ".join(flat)


def transform_static(segment: str) -> str:
    return convert_tokens(segment)


def process(text: str) -> tuple[str, set[str]]:
    unknown: set[str] = set()

    def repl_double(m: re.Match) -> str:
        raw = m.group(1)
        for t in raw.split():
            if t not in M and not is_hook(t):
                unknown.add(t)
        return 'className="' + transform_static(raw) + '"'

    def repl_single(m: re.Match) -> str:
        raw = m.group(1)
        for t in raw.split():
            if t not in M and not is_hook(t):
                unknown.add(t)
        return "className={'%s'}" % transform_static(raw)

    def repl_template(m: re.Match) -> str:
        raw = m.group(1)
        # split on ${...} preserving expressions
        parts = re.split(r"(\$\{[^}]*\})", raw)
        rebuilt = []
        for part in parts:
            if part.startswith("${"):
                rebuilt.append(part)
            else:
                rebuilt.append(transform_static(part))
        return "className={`" + "".join(rebuilt) + "`}"

    text = re.sub(r'className="([^"]*)"', repl_double, text)
    text = re.sub(r"className=\{'([^']*)'\}", repl_single, text)
    text = re.sub(r"className=\{`([^`]*)`\}", repl_template, text)
    return text, unknown


def main() -> None:
    files = [p for p in ROOT.rglob("*.tsx") if not p.name.endswith(".test.tsx")]
    all_unknown: dict[str, set[str]] = {}
    for path in files:
        original = path.read_text(encoding="utf-8")
        updated, unknown = process(original)
        if updated != original:
            path.write_text(updated, encoding="utf-8")
        if unknown:
            all_unknown[str(path.relative_to(ROOT))] = unknown
    print(f"processed {len(files)} files")
    for path, tokens in sorted(all_unknown.items()):
        print(path, "->", " ".join(sorted(tokens)))


if __name__ == "__main__":
    main()
