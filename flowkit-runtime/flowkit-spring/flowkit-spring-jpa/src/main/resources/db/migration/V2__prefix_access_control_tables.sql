alter table users rename to ${flowkitTablePrefix}users;
alter table roles rename to ${flowkitTablePrefix}roles;
alter table permissions rename to ${flowkitTablePrefix}permissions;
alter table user_roles rename to ${flowkitTablePrefix}user_roles;
alter table role_permissions rename to ${flowkitTablePrefix}role_permissions;
alter table audit_entries rename to ${flowkitTablePrefix}audit_entries;
