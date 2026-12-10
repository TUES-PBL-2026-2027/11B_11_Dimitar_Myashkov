# VeloRoute – модел на данните (E/R) и схема на базата данни

Димитър Мяшков, 11 Б · проект VeloRoute · предмет БД

Документът описва релационния модел на VeloRoute преди имплементацията на сървъра (етап 3). Той уточнява ER диаграмата от идейния документ (раздел 9, фиг. 5): типове, ключове, ограничения, индекси, правила при изтриване и нормализация. Пълният SQL е в [`schema.sql`](schema.sql). Той ще стане първата Flyway миграция (`V1__init.sql`) и вече е проверен върху PostgreSQL 16 + PostGIS 3.4 (раздел 9).

## 1. Какво пази базата и какво не

**В базата (PostgreSQL 16 + PostGIS):** потребители, запазени маршрути, готови маршрути и техните точки, оценки, доклади за препятствия и потвържденията им.

**Не е в базата:** пътната мрежа (графът). Тя има около 310 000 възела и 662 000 ребра за София, променя се само при нов импорт веднъж седмично и трябва да се обхожда много бързо. Затова импортерът я записва във файла `graph.bin`, а сървърът я държи в паметта. Базата пази само резултатите от маршрутизацията (линии и статистика), не самата мрежа.

## 2. ER диаграма

```mermaid
erDiagram
    users ||--o{ saved_routes : "запазва"
    users |o--o{ preset_routes : "създава"
    preset_routes ||--|{ preset_route_waypoints : "минава през"
    users ||--o{ route_ratings : "дава"
    preset_routes ||--o{ route_ratings : "получава"
    users |o--o{ obstacles : "докладва"
    users |o--o{ obstacles : "преглежда (модератор)"
    users ||--o{ obstacle_confirmations : "потвърждава"
    obstacles ||--o{ obstacle_confirmations : "има"

    users {
        bigint id PK
        varchar username UK "3-32 знака, уникално без значение от регистъра"
        varchar email UK "уникално без значение от регистъра"
        varchar password_hash "BCrypt"
        varchar role "USER или MODERATOR"
        timestamptz created_at
    }
    saved_routes {
        bigint id PK
        bigint user_id FK "NOT NULL"
        varchar name
        LINESTRING geometry "SRID 4326"
        varchar profile "CITY, MOUNTAIN, CARGO"
        boolean allow_pushing
        varchar trip_mode "A_TO_B, ROUND_TRIP, LOOP или NULL"
        numeric target_km "само при поход"
        varchar hilliness "FLAT, SOME_HILLS, HILLY"
        POINT stop_location "само при ROUND_TRIP"
        numeric distance_m
        numeric ascent_m
        numeric descent_m
        timestamptz created_at
    }
    preset_routes {
        bigint id PK
        varchar name UK
        text description
        varchar area
        varchar profile
        LINESTRING geometry "SRID 4326"
        POINT start_location "генерирана от geometry"
        numeric distance_m
        numeric ascent_m
        numeric descent_m
        numeric max_grade "%"
        numeric unpaved_share "0..1"
        numeric bike_infra_share "0..1"
        numeric difficulty_score
        varchar difficulty "EASY, MEDIUM, HARD"
        bigint created_by FK "NULL при изтрит автор"
        timestamptz created_at
        timestamptz updated_at
    }
    preset_route_waypoints {
        bigint preset_route_id PK,FK
        smallint seq PK "0, 1, 2 ..."
        POINT location
    }
    route_ratings {
        bigint preset_route_id PK,FK
        bigint user_id PK,FK
        smallint stars "1-5"
        text comment
        timestamptz created_at
        timestamptz updated_at
    }
    obstacles {
        bigint id PK
        bigint reported_by FK "NULL при изтрит автор"
        POINT location "SRID 4326"
        varchar type "STAIRS, CONSTRUCTION, ..."
        text description
        varchar photo_key "ключ на снимката в MinIO / S3"
        varchar status "PENDING, ACTIVE, RESOLVED"
        bigint reviewed_by FK "модератор"
        timestamptz reviewed_at
        timestamptz created_at
        timestamptz resolved_at
    }
    obstacle_confirmations {
        bigint obstacle_id PK,FK
        bigint user_id PK,FK
        boolean still_there
        timestamptz created_at
    }
```

*Фигура 1. ER диаграма (нотация „врана крак“: `||` точно един, `|o` нула или един, `o{` нула или много, `|{` един или много).*

## 3. Връзки

| Връзка | Вид | Реализация | При изтриване на родителя |
|---|---|---|---|
| потребител → запазени маршрути | 1:N | `saved_routes.user_id` NOT NULL | изтриват се (CASCADE) |
| потребител → създадени готови маршрути | 1:N, незадължителна | `preset_routes.created_by` | маршрутът остава, авторът става NULL |
| готов маршрут → точки | 1:N | `preset_route_waypoints.preset_route_id` | изтриват се (CASCADE) |
| потребител ↔ готов маршрут (оценка) | M:N с атрибути | таблица `route_ratings`, PK (маршрут, потребител) | изтриват се (CASCADE) от двете страни |
| потребител → докладвани препятствия | 1:N, незадължителна | `obstacles.reported_by` | докладът остава, авторът става NULL |
| модератор → прегледани препятствия | 1:N, незадължителна | `obstacles.reviewed_by` | докладът остава, `reviewed_at` се пази |
| потребител ↔ препятствие (потвърждение) | M:N с атрибути | таблица `obstacle_confirmations`, PK (препятствие, потребител) | изтриват се (CASCADE) от двете страни |

Правилата при изтриване следват смисъла на данните. Личните данни на изтрит потребител изчезват: запазени маршрути, оценки и потвърждения. Общите данни остават: готовите маршрути и докладите за препятствия са полезни за всички, затова връзката към автора става NULL.

## 4. Таблици

Общи правила:
- Ключовете са `BIGINT GENERATED ALWAYS AS IDENTITY`, стандартният SQL вариант на `BIGSERIAL`.
- Времената са `TIMESTAMPTZ` със стойност по подразбиране `now()`.
- Дължините и височините са в метри, а дяловете са числа от 0 до 1.
- Изброимите типове са `VARCHAR` + `CHECK` с имената на Java enum-ите (`@Enumerated(EnumType.STRING)` в JPA). Нова стойност се добавя с миграция, която сменя `CHECK`.
- Геометриите са в WGS 84 (SRID 4326), както GPS и OpenStreetMap.

### 4.1. `users` – потребители

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `id` | BIGINT | PK, identity | |
| `username` | VARCHAR(32) | NOT NULL, 3–32 знака `[A-Za-z0-9_.-]`, уникален без значение от регистъра | показвано име |
| `email` | VARCHAR(254) | NOT NULL, съдържа `@`, уникален без значение от регистъра | за вход |
| `password_hash` | VARCHAR(100) | NOT NULL | BCrypt хеш; паролата никога не се пази |
| `role` | VARCHAR(16) | NOT NULL, `USER` / `MODERATOR`, по подразбиране `USER` | права |
| `created_at` | TIMESTAMPTZ | NOT NULL | |

Уникалността без значение от регистъра е чрез индекси върху `lower(username)` и `lower(email)`. Така `Ivan@abv.bg` и `ivan@abv.bg` не могат да са два акаунта.

### 4.2. `saved_routes` – запазени маршрути и походи

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `user_id` | BIGINT | NOT NULL, FK → `users`, CASCADE | собственик |
| `name` | VARCHAR(100) | NOT NULL, не празно | |
| `geometry` | geometry(LineString, 4326) | NOT NULL | линията на маршрута |
| `profile` | VARCHAR(16) | NOT NULL, `CITY` / `MOUNTAIN` / `CARGO` | велопрофил |
| `allow_pushing` | BOOLEAN | NOT NULL, по подразбиране TRUE | разрешено ли е кратко бутане |
| `trip_mode` | VARCHAR(16) | `A_TO_B` / `ROUND_TRIP` / `LOOP` или NULL | NULL = обикновен маршрут A→Б |
| `target_km` | NUMERIC(5,1) | 0 < x ≤ 300 | желана дължина на похода |
| `hilliness` | VARCHAR(16) | `FLAT` / `SOME_HILLS` / `HILLY` | желан релеф на похода |
| `stop_location` | geometry(Point, 4326) | | спирка при отиване и връщане (напр. магазин) |
| `distance_m`, `ascent_m`, `descent_m` | NUMERIC | NOT NULL, ≥ 0 | статистика от маршрутизатора |
| `created_at` | TIMESTAMPTZ | NOT NULL | |

Ограничения между колоните:
- `saved_routes_trip_complete`: `trip_mode`, `target_km` и `hilliness` са или трите попълнени (поход), или трите NULL (обикновен маршрут).
- `saved_routes_stop_only_on_round_trip`: `stop_location` е попълнена точно когато `trip_mode = 'ROUND_TRIP'`.

### 4.3. `preset_routes` – готови маршрути

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `name` | VARCHAR(120) | NOT NULL, UNIQUE | напр. „Южен парк – Борисова градина“ |
| `description` | TEXT | | |
| `area` | VARCHAR(80) | | район, за филтриране |
| `profile` | VARCHAR(16) | NOT NULL, по подразбиране `CITY` | профил, с който е изчислен |
| `geometry` | geometry(LineString, 4326) | NOT NULL | изчислена през точките от `preset_route_waypoints` |
| `start_location` | geometry(Point, 4326) | генерирана: `ST_StartPoint(geometry)` | за търсене „близо до мен“ |
| `distance_m`, `ascent_m`, `descent_m` | NUMERIC | NOT NULL, ≥ 0 | |
| `max_grade` | NUMERIC(4,1) | NOT NULL, ≥ 0 | максимален наклон, % |
| `unpaved_share` | NUMERIC(4,3) | 0..1 | дял без настилка (P_unpaved) |
| `bike_infra_share` | NUMERIC(4,3) | 0..1 | дял по велоалеи (P_bikeInfra) |
| `difficulty_score` | NUMERIC(5,1) | NOT NULL | S от формулата за трудност |
| `difficulty` | VARCHAR(8) | NOT NULL, `EASY` / `MEDIUM` / `HARD` | клас по S |
| `created_by` | BIGINT | FK → `users`, SET NULL | модераторът, който го е добавил |
| `created_at`, `updated_at` | TIMESTAMPTZ | NOT NULL | |

Колоните съдържат всичко, нужно за формулата за трудност от идейния документ:

`S = D_km + 1.5 × (ascent_m / 100) + 0.6 × maxGrade% + 8 × P_unpaved − 4 × P_bikeInfra`

### 4.4. `preset_route_waypoints` – точки на готов маршрут

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `preset_route_id` | BIGINT | PK, FK → `preset_routes`, CASCADE | |
| `seq` | SMALLINT | PK, ≥ 0 | пореден номер: 0 = начало, последната = край |
| `location` | geometry(Point, 4326) | NOT NULL | |

Точките са източникът на истината за готовия маршрут. След всеки седмичен импорт на картата маршрутът се изчислява отново през тях, защото линията може да се промени (нова алея, затворена улица).

### 4.5. `route_ratings` – оценки и коментари

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `preset_route_id` | BIGINT | PK, FK → `preset_routes`, CASCADE | |
| `user_id` | BIGINT | PK, FK → `users`, CASCADE | |
| `stars` | SMALLINT | NOT NULL, 1–5 | |
| `comment` | TEXT | до 2000 знака | |
| `created_at`, `updated_at` | TIMESTAMPTZ | NOT NULL | |

Съставният първичен ключ (маршрут, потребител) гарантира, че всеки потребител оценява даден маршрут най-много веднъж. Нова оценка заменя старата (UPDATE).

### 4.6. `obstacles` – доклади за препятствия

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `id` | BIGINT | PK | |
| `reported_by` | BIGINT | FK → `users`, SET NULL | |
| `location` | geometry(Point, 4326) | NOT NULL | |
| `type` | VARCHAR(16) | `STAIRS` / `CONSTRUCTION` / `CLOSED_PATH` / `HIGH_KERB` / `OTHER` | |
| `description` | TEXT | до 1000 знака | |
| `photo_key` | VARCHAR(200) | | ключ на снимката в MinIO / S3 |
| `status` | VARCHAR(16) | NOT NULL, `PENDING` / `ACTIVE` / `RESOLVED`, по подразбиране `PENDING` | маршрутизаторът заобикаля само `ACTIVE` |
| `reviewed_by` | BIGINT | FK → `users`, SET NULL | модераторът, който е решил |
| `reviewed_at` | TIMESTAMPTZ | | |
| `created_at` | TIMESTAMPTZ | NOT NULL | |
| `resolved_at` | TIMESTAMPTZ | | |

Ограничения:
- `obstacles_resolved_has_time`: статусът е `RESOLVED` точно когато `resolved_at` е попълнено.
- `obstacles_reviewer_has_time`: ако има `reviewed_by`, има и `reviewed_at`. Обратното не е задължително, защото модераторът може да бъде изтрит, а времето на решението остава.
- `obstacles_times_in_order`: прегледът и отстраняването не могат да са преди доклада.

Снимката се пази като ключ на обект, не като публичен URL. Сървърът проверява правата и издава временна връзка, а хранилището може да се смени (MinIO локално, S3 в облака), без да се променят данните.

### 4.7. `obstacle_confirmations` – потвърждения

| Колона | Тип | Ограничения | Описание |
|---|---|---|---|
| `obstacle_id` | BIGINT | PK, FK → `obstacles`, CASCADE | |
| `user_id` | BIGINT | PK, FK → `users`, CASCADE | |
| `still_there` | BOOLEAN | NOT NULL | TRUE = още е там, FALSE = вече го няма |
| `created_at` | TIMESTAMPTZ | NOT NULL | |

Свързваща таблица за M:N. Всеки потребител гласува за дадено препятствие най-много веднъж.

## 5. Индекси

| Индекс | Таблица | Вид | За коя заявка |
|---|---|---|---|
| `users_username_uq`, `users_email_uq` | users | UNIQUE B-tree върху `lower(...)` | вход, проверка при регистрация |
| `saved_routes_user_idx` | saved_routes | B-tree (`user_id`, `created_at DESC`) | „моите маршрути“, най-новите първи |
| `saved_routes_geometry_gix` | saved_routes | GiST | пространствени заявки |
| `preset_routes_filter_idx` | preset_routes | B-tree (`difficulty`, `distance_m`) | филтър по трудност и дължина |
| `preset_routes_geometry_gix` | preset_routes | GiST | маршрути във видимата част на картата |
| `preset_routes_start_gix` | preset_routes | GiST върху `start_location::geography` | „до 5 км от мен“ (в метри) |
| `route_ratings_user_idx` | route_ratings | B-tree | оценките на потребител, изтриване на потребител |
| `obstacles_location_gix` | obstacles | GiST | всички доклади в даден район (модератор) |
| `obstacles_active_gix` | obstacles | частичен GiST, `WHERE status = 'ACTIVE'` | маршрутизаторът зарежда активните препятствия около маршрута |
| `obstacles_queue_idx` | obstacles | B-tree (`status`, `created_at`) | опашката на модератора |
| `obstacle_confirmations_user_idx` | obstacle_confirmations | B-tree | изтриване на потребител |

Индексите по първичните ключове и UNIQUE се създават автоматично. Съставните първични ключове започват с родителя, затова обслужват и заявките „оценките на маршрут“ и „потвържденията на препятствие“.

## 6. Нормализация

**1НФ.** Всички стойности са атомарни. Точките на готов маршрут не са масив в `preset_routes`, а отделни редове в `preset_route_waypoints` с пореден номер. Геометриите (`LINESTRING`, `POINT`) са един атомарен пространствен тип, не списък от колони.

**2НФ.** Таблиците със съставен ключ са `preset_route_waypoints`, `route_ratings` и `obstacle_confirmations`. Всяка неключова колона в тях (`location`, `stars`, `comment`, `still_there`) зависи от целия ключ: точката е n-тата точка на конкретен маршрут, а оценката е на конкретен потребител за конкретен маршрут.

**3НФ / BCNF.** Във всяка таблица единственият детерминант е първичният ключ, плюс `username` и `email` при `users` и `name` при `preset_routes`, които също са кандидат-ключове. Данни за потребителя (име, имейл) не се повтарят в другите таблици, а се свързват чрез външен ключ.

**Съзнателно пазени производни стойности.** Те са изчислени от маршрутизатора, а не от данните в базата:
- `distance_m`, `ascent_m`, `descent_m`, `max_grade`, `unpaved_share`, `bike_infra_share` идват от ребрата на графа и релефа (FABDEM), които не са в базата. Не могат да се пресметнат със SQL, затова се пазят като резултат.
- `difficulty_score` и `difficulty` са функция на горните стойности и на теглата в `DifficultyWeights`. Пазят се, за да може каталогът да се филтрира по трудност с индекс. Пресмятат се наново за всички маршрути в една транзакция, когато маршрутите се преизчислят след импорт или когато теглата се калибрират (етап 5).
- `start_location` е **генерирана колона** (`GENERATED ALWAYS AS (ST_StartPoint(geometry)) STORED`). Базата сама я поддържа, така че не може да се разминава с линията, а може да има собствен индекс.
- `average_stars` **не** се пази. Средната оценка се смята със заявка (`avg(stars)`), за да не се разминава с оценките.

## 7. Правила, които се проверяват в сървъра

Някои правила засягат няколко таблици или настройки и не могат да бъдат `CHECK`. Те се проверяват в услугите (`ObstacleService`, `RouteService`) и се покриват с тестове:
- потребител не може да потвърди собствения си доклад;
- готов маршрут има поне 2 точки;
- само `MODERATOR` може да одобрява и затваря доклади и да добавя готови маршрути;
- колко потвърждения правят доклад активен или отстранен се решава в етап 6 и се пази в конфигурацията, не в схемата.

## 8. Примерни заявки

Готови маршрути, които започват до 5 км от потребителя, със средна оценка:

```sql
SELECT p.id, p.name, p.difficulty, p.distance_m / 1000 AS km,
       round(avg(r.stars), 1) AS stars, count(r.user_id) AS ratings
FROM preset_routes p
LEFT JOIN route_ratings r ON r.preset_route_id = p.id
WHERE p.difficulty = 'EASY'
  AND ST_DWithin(p.start_location::geography,
                 ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, 5000)
GROUP BY p.id
ORDER BY p.distance_m;
```

Активните препятствия във видимата част на картата (използва частичния GiST индекс):

```sql
SELECT id, type, ST_X(location) AS lon, ST_Y(location) AS lat
FROM obstacles
WHERE status = 'ACTIVE'
  AND location && ST_MakeEnvelope(:west, :south, :east, :north, 4326);
```

Опашката на модератора с броя гласове „още е там“ и „вече го няма“:

```sql
SELECT o.id, o.type, o.created_at,
       count(c.user_id) FILTER (WHERE c.still_there)     AS still_there,
       count(c.user_id) FILTER (WHERE NOT c.still_there) AS gone
FROM obstacles o
LEFT JOIN obstacle_confirmations c ON c.obstacle_id = o.id
WHERE o.status = 'PENDING'
GROUP BY o.id
ORDER BY o.created_at;
```

## 9. Проверка

`schema.sql` е изпълнен върху PostgreSQL 16 + PostGIS 3.4 (Docker образ `postgis/postgis:16-3.4`) с примерни данни:
- **Примерните заявки** от раздел 8 връщат очакваните редове.
- **Грешни данни:** всички 13 опита за грешен запис са отхвърлени с правилното ограничение. Опитите са: повторно потребителско име или имейл с други главни букви, непозволена роля, втора оценка на същия маршрут, 6 звезди, поход без дължина, спирка без отиване и връщане, точка вместо линия, дял над 1, `RESOLVED` без време, непознат вид препятствие, второ потвърждение и потвърждение от несъществуващ потребител.
- **Правилата при изтриване** работят както в раздел 3.
- **Индексите:** `EXPLAIN` показва, че заявките за активни препятствия и за маршрути „близо до мен“ използват своите GiST индекси.

## 10. Промени спрямо идейния документ (фиг. 5)

| Промяна | Защо |
|---|---|
| нова таблица `preset_route_waypoints` | маршрутът се преизчислява през точките след всеки импорт на картата |
| `preset_routes`: `unpaved_share`, `descent_m`, `profile`, генерирана `start_location`, `updated_at` | `P_unpaved` е нужен за формулата за трудност; началната точка е за „близо до мен“ |
| `saved_routes`: `trip_mode`, `target_km`, `hilliness`, `stop_location`, `allow_pushing`, `descent_m` | походите с избрана дължина (A→Б, отиване и връщане през спирка, обиколка) могат да се запазват |
| `route_ratings`: съставен PK вместо `id` | една оценка на потребител за маршрут |
| `obstacles`: `reviewed_by`, `reviewed_at`; `photo_key` вместо `photo_url` | кой модератор е решил и кога; снимката е обект в MinIO / S3 |
| уникалност на `username` / `email` без значение от регистъра | без дублирани акаунти |
| правила `ON DELETE` | личните данни се изтриват с потребителя, общите остават |
| `GENERATED ALWAYS AS IDENTITY` вместо `BIGSERIAL` | стандартният SQL вариант, същият резултат |

## 11. Миграции

Схемата се създава и променя само чрез Flyway миграции в `backend/src/main/resources/db/migration/`. `V1__init.sql` ще бъде този файл. Всяка следваща промяна е нов файл (`V2__...`), а вече приложена миграция никога не се редактира. Тестовете на хранилищата (етап 3) пускат миграциите върху истински PostGIS чрез Testcontainers.
