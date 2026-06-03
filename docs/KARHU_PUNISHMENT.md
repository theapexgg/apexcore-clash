# Karhu / Anticheat Punishment Setup

Replace LiteBans auto-ban with ApexCore ladder bans.

## Karhu config

```yaml
Punishment:
  AutoBan:
    Enabled: true
  Command:
    Enabled: true
    Global: true
    Execute:
      - acban %PLAYER% Cheating
  Announce:
    Enabled: false
```

Announce lines are handled by ApexCore (`punishments.yml` → `announce.ban`).

## Behavior

- Each detection runs `/acban <player> Cheating`.
- ApexCore auto-escalates: **3d → 7d → 30d → perm** (jail/prison, not blacklist).
- Issuer shown in logs: `AntiCheat` (config: `config.yml` → `punishments.anticheat-issuer`).

## Server ops

1. Remove LiteBans from `plugins/`.
2. Update Karhu as above.
3. Grep proxy/scripts for `litebans` and replace with ApexCore commands.

## Blacklist vs ban

- **Ban** (`/ban`, `/acban`): jail — player can join and mine.
- **Blacklist** (`/blacklist`): login deny — player cannot connect.
