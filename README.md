# FuryRaids

Объединённые исходники ERegionPlus и ETNT для Paper 1.21 и Java 21.

```text
src/main/java/com/agent1k/
├── FuryRaids.java
├── api/
├── file/
├── region/
└── tnt/
```

`FuryRaids` — единственный класс JavaPlugin. Он подключает обе системы, регистрирует обработчики и плейсхолдеры, сохраняет данные и перезагружает настройки.

## Файлы настроек

- `region/config.yml` — кеш, регионы, частицы и голограммы.
- `region/db.yml` — выбор SQLite/MySQL и настройки подключения.
- `region/telegram.yml` — бот Telegram, привязка аккаунтов и тексты уведомлений о рейдах.
- `region/block.yml` — типы блоков привата, прочность и ремонт.
- `tnt/tnt.yml` — типы TNT, урон ядрам и общие настройки TNT в секции settings.
- `region/messages.yml` — сообщения регионов и значения их плейсхолдеров.
- `tnt/messages.yml` — сообщения TNT.
- `region/menu/menu.yml` — меню региона.
- `region/region.sqlite` — база созданных регионов SQLite в папке `plugins/FuryRaids`; имя задаётся в `region/db.yml`.

## База данных

В `region/db.yml` параметр `database-type.type` принимает `sqlite` или `mysql`. Для SQLite настройка `sqlite.file` задаёт имя файла внутри папки `region`. Для MySQL укажите адрес, порт, существующую базу, имя пользователя и пароль; `mysql.use-ssl` включает обязательное TLS-подключение. Таблица `regions` создаётся автоматически. Оба варианта сохраняют владельца, участников, флаги, координаты, тип и прочность региона.

`dbConfig` загружает настройки, `dbType` задаёт тип базы. `SQLite` и `MYSQl` самостоятельно подключаются к своей базе и сохраняют данные регионов.

Изменения подключения применяются после перезапуска сервера. При `/ps admin reload` или `/tnt reload` плагин сообщит, если требуется перезапуск, и продолжит работать с текущей базой. Данные между SQLite и MySQL автоматически не переносятся: перед переключением перенесите таблицу `regions` в целевую базу. Не запускайте сервер с пустой базой вместо существующей: синхронизация WorldGuard удаляет управляемые регионы, которых нет в выбранной базе.

Путь SQLite берётся только из `sqlite.file` в `region/db.yml`. Автоматического поиска и переноса старых файлов нет. При ошибке подключения или загрузки данных плагин отключается до синхронизации WorldGuard.

## Команды и совместимость

Команды `/ps` и `/tnt` поддерживают прежние подкоманды и алиасы. `/ps admin reload` и `/tnt reload` перезагружают настройки обеих систем.

Права `eregionplus.*` и `etnt.*` сохранены. Новые плейсхолдеры: `%region_owner%`, `%region_members%`, `%region_id%`, `%region_type%`, `%region_radius%`, `%region_x_y_z%`, `%region_flag_explosion%`, `%region_owned_count%`. Для TNT: `%tnt_types_count%`, `%tnt_type_name_mini%`, `%tnt_type_radius_mini%`, `%tnt_type_damage_mini%`. Идентификаторы регионов WorldGuard и NBT-ключи предметов и размещённого TNT оставлены совместимыми с исходными плагинами.

При переходе с установленных ERegionPlus и ETNT остановите сервер и сохраните резервные копии. Перенесите старую базу регионов в `plugins/FuryRaids/region` под именем, указанным в `sqlite.file` файла `region/db.yml`, **до первого запуска**. Файлы регионов перенесите в `plugins/FuryRaids/region`, файлы TNT — в `plugins/FuryRaids/tnt`. У сообщений TNT имя `messages.yml` внутри папки `tnt`. Общие настройки TNT перенесите в секцию `settings` файла `tnt/tnt.yml`. Обновите плейсхолдеры в своих сообщениях, меню и голограммах.

Используйте FuryRaids вместо отдельных ERegionPlus и ETNT. API регионов находится в `com.agent1k.api`; главные классы — `FuryRaidsAPI` и `FuryRaidsProvider`. Внешним плагинам потребуется изменить импорты и зависимость на FuryRaids.

## Зависимости

Из ERegionPlus перенесены WorldGuard 7.0.12, DecentHolograms 2.8.9 и SQLite JDBC 3.44.0.0. Общие зависимости обоих проектов: Paper API 1.21, PlaceholderAPI 2.11.6 и JetBrains Annotations 24.1.0. В `pom.xml` каждая зависимость указана один раз.

WorldGuard обязателен. PlaceholderAPI и DecentHolograms подключаются при наличии. Без DecentHolograms голограммы используют TextDisplay; без PlaceholderAPI плейсхолдеры остаются текстом. SQLite JDBC и MySQL Connector/J 8.4.0 загружаются сервером через `libraries` в `plugin.yml`.

## Прочность ядра

`durability` у типа в `region/block.yml` задаёт максимум нового ядра. Значение 0 делает его неуязвимым к взрывам. Начальные значения: 5, 10, 15. В `tnt/tnt.yml` настройка `region-damage` каждого типа задаёт урон за один взрыв: mini — 1, cluster — 2, nuke — 8. Для обычного TNT и вагонетки используется `settings.region-damage`, по умолчанию 1. Урон 0 отключает повреждение ядер этим типом TNT.

Ядро получает урон в пределах четырёх блоков от центра взрыва; если радиус TNT меньше четырёх, используется его радиус. Стены не поглощают урон прочности. Отменённые взрывы и запреты WorldGuard учитываются. TNT и вагонетки с TNT разрушают обычные блоки региона без переключаемого флага. Флаг explosion применяется к остальным взрывам. Центральный блок защищён от обычного разрушения взрывом и получает урон через систему прочности. При нуле прочности удаляются ядро и регион WorldGuard, предмет ядра не выпадает.

```yaml
repair:
  material: DIAMOND
  restore: 3
  cooldown-after-damage: 60
```

Владелец ремонтирует ядро ПКМ выбранным материалом. Расходуется один предмет и восстанавливается до трёх единиц, не больше максимума. При полной прочности предмет не расходуется. После последнего урона нужно подождать 60 секунд; до окончания этого времени ядро также нельзя забрать киркой. Для обычного открытия меню уберите ремонтный материал из руки.

Прочность, максимум и время последнего повреждения сохраняются в выбранной базе. Старые базы получают новые столбцы автоматически, старые регионы — начальную прочность своего типа. При снятии и повторной установке состояние сохраняется в предмете. Изменение максимума в конфиге применяется к новым ядрам, у существующих сохраняется записанный максимум.

Плейсхолдеры прочности: `%region_durability%`, `%region_max_durability%`, `%region_durability_percent%`. В голограммах используется собственный регион, даже когда владелец офлайн или находится в другом месте.

## Telegram

Код находится в `region/telegram`, настройки загружает `region/config/TelegramConfig`, подкоманду обрабатывает `region/command/sub/TgCMD`.

Создайте бота через @BotFather, укажите его токен в `bot.token` файла `region/telegram.yml` и включите `enabled: true`. Затем выполните `/ps admin reload` или перезапустите сервер. Имя бота определяется автоматически. Для одного токена должен работать один обработчик обновлений: текущая реализация использует long polling и не подключается поверх существующего webhook. Подключения к API другого плагина привязок пока нет. Справочник Telegram: https://core.telegram.org/bots/api#getupdates.

- `/ps tg` — справка.
- `/ps tg link` — получить одноразовый код и ссылку на бота. В боте отправьте `/link КОД` или откройте ссылку и нажмите «Запустить».
- `/ps tg unlink` — удалить привязку и отменить неотправленные сообщения в очереди.
- `/ps tg status` — проверить привязку.

Также работает `/ps telegram`. Право `eregionplus.tg` включено по умолчанию. Привязка относится к аккаунту Minecraft и всем его регионам; один Telegram связывается с одним аккаунтом Minecraft. Привязки сохраняются в таблице `telegram_links` выбранной SQLite/MySQL. Коды живут 180 секунд по умолчанию, используются один раз и сбрасываются при перезагрузке настроек или перезапуске.

По умолчанию включены уведомления об уроне ядру и его уничтожении. Первый удар отправляется сразу; следующие уведомления об уроне одному региону отправляются не чаще одного раза в 60 секунд. Сообщение об уничтожении не ограничивается этим интервалом. Уведомления об успешном ремонте включаются отдельно через `notifications.repaired.enabled`. Отменённые взрывы и изменения, которые не удалось сохранить, не вызывают уведомления.

Тексты, строки и включение каждого уведомления настраиваются в `region/telegram.yml`. Тексты Telegram отправляются без Markdown/HTML-разметки, цветовые коды Minecraft удаляются. Поддерживаются существующие плейсхолдеры `%region_owner%`, `%region_x_y_z%`, `%region_members%`, `%region_durability%`, `%region_max_durability%` и новый `%region_world%`. Подстановка выполняется через PlaceholderAPI с контекстом конкретного региона, в том числе при офлайн-владельце. Без PlaceholderAPI эти плейсхолдеры остаются текстом, как и в других файлах плагина.

Параметры самого действия подставляются системой Telegram: `%region_damage%` — урон текущего удара, `%region_restore%` — восстановленная прочность; в сообщениях привязки доступны `%region_bot%`, `%region_code%`, `%region_link%`, `%region_seconds%`, `%region_chat_id%` и `%region_player%` в соответствующих сообщениях. HTTP-запросы выполняются вне серверного потока, очередь ограничена; при ошибках сети и ограничении частоты отправки предусмотрены повторные попытки. Токен и коды не записываются в журнал плагина.

## Git и JitPack

Создайте пустой репозиторий FuryRaids в GitHub, замените YOUR_LOGIN своим логином и выполните:

```powershell
Set-Location D:\UPlugin\FuryRaids
git add .
git commit -m "FuryRaids: regions, TNT and core durability"
git branch -M main
git remote add origin https://github.com/YOUR_LOGIN/FuryRaids.git
git push -u origin main
git tag v1.0
git push origin v1.0
```

Откройте https://jitpack.io, найдите YOUR_LOGIN/FuryRaids и выберите Get it для v1.0. jitpack.yml задаёт Java 21 и Maven install без тестов. Успешность удалённой сборки нужно проверить на JitPack.

Подключение в другом Maven-плагине:

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>
<dependencies>
    <dependency>
        <groupId>com.github.YOUR_LOGIN</groupId>
        <artifactId>FuryRaids</artifactId>
        <version>v1.0</version>
        <scope>provided</scope>
    </dependency>
</dependencies>
```

В plugin.yml использующего API плагина добавьте `depend: [FuryRaids]`.

```java
import com.agent1k.api.FuryRaidsAPI;
import com.agent1k.api.FuryRaidsProvider;

FuryRaidsAPI api = FuryRaidsProvider.get();
```

Модели и события находятся в com.agent1k.api.model и com.agent1k.api.event. У модели Region доступны getDurability(), getMaxDurability() и getLastDamageTime(). Настройка JitPack: https://docs.jitpack.io/building/.
