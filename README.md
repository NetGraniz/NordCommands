# NordCommands

Choose which commands players can see and use on Paper, Folia and Velocity. Assign permissions to players and moderators.

## Install

1. Download [the latest NordCommands release](https://github.com/NetGraniz/NordCommands/releases/latest).
2. Stop your Paper or Folia server or Velocity proxy. Put the JAR in its `plugins` folder. Remove any older NordCommands JAR.
3. Start it to create the settings files. Use the same JAR on each platform and configure each installation separately.

Supports Minecraft 26.3. Built with Java 25. The proxy uses the Velocity 3.4 API.

**The command list starts empty.** Keep console access while setting up. On Paper and Folia, NordCommands rejects operator accounts. Use the console to remove OP before joining.

## Allow commands

In the plugin folder on each server or proxy, edit `config.yml`. For example, to allow two NordChat commands on the game server, set:

```yaml
allowed-commands: [msg, reply]
```

Use command names without a slash, prefix or arguments. Add aliases such as `r` separately. Players still need the permission for each command.

The filter can remove commands from the command tree. It cannot grant permissions or add commands that another plugin has hidden. Velocity filters its own registered commands. Configure backend commands on Paper or Folia.

## Permissions

In `permissions.yml`, keep the existing groups. Add permissions under `groups.players.permissions` for everyone or `groups.moderators.permissions` for staff. For example, add `nordbans.tempban: true` under moderator permissions to allow temporary bans.

Replace `members: {}` with the following, using the moderator's real UUID:

```yaml
members:
  "12345678-1234-4123-8123-123456789abc": moderators
```

Velocity requires online mode for moderator access. On Paper and Folia, use Velocity modern forwarding and set both `proxies.velocity.enabled` and `proxies.velocity.online-mode` to `true` in `paper-global.yml`. Block direct connections to the game server.

- `nordcommands.admin` allows `/nordcommands reload` and `/nordcommands health`.
- `nordcommands.bypass` skips command filtering. Both permissions are off for players in the supplied policy.

Run `nordcommands reload` in each console. On Paper and Folia, use the console commands `nordcommands permissions reload` and `nordcommands permissions status` for permission changes.

## License

Current development and releases starting with 3.0.2 are licensed under [GNU GPL v3.0 only](LICENSE). Releases through 3.0.1 remain under the license stated on their release pages.
