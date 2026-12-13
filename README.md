# FastFood Network

Учебное веб-приложение для работы ресторана. В одном интерфейсе можно оформлять закупки, учитывать складские партии, вести заказы посетителей от черновика до выдачи и строить отчёт по выданным заказам.


## Возможности

Раздел Что можно сделать
| Закупки | Создать заказ поставщику, получить имитированный ответ, зарегистрировать отгрузку и прибытие, проверить поставку, принять её или оформить возврат. |
| Склад | Просмотреть партии, пригодный остаток и историю движений, списать продукты по FEFO и просрочку, провести инвентаризацию, подготовить закупку при дефиците. |
| Заказы | Создать и изменить черновик, передать его на кухню, отметить готовность позиций, выдать заказ или отменить его до начала приготовления. |
| Аналитика | Посмотреть число и сумму выданных заказов за период. Отчёт читает ClickHouse. |

В курсовом проекте реализованы `Purchasing`, `Inventory` и `Orders`. Поставщик имитируется, а кассир выбирает блюда из демонстрационного меню. Расход ингредиентов оформляется самостоятельной операцией на складе. Прогнозирование, межскладские перемещения, управление меню с рецептурами и контроль качества уже хранящихся партий относятся к развитию системы.

## Технологии и требования

- **Java 21**, Spring Boot 4.2, Spring MVC и Thymeleaf.
- **PostgreSQL** для операционных данных, JDBC для доступа к ним и Flyway для миграций.
- **ClickHouse 25.8** для модели чтения аналитики.
- **Docker Desktop** с Docker Compose для локальных баз и запуска тестов.
- **Maven Wrapper** входит в проект. При первом запуске потребуется загрузить дистрибутив и зависимости.
- JUnit, MockMvc, Testcontainers и ArchUnit используются в тестах.

## Запуск в Windows

Запусти Docker Desktop. Открой PowerShell в корне проекта, где находятся `pom.xml`, `compose.yaml` и `mvnw.cmd`.

```powershell
java -version
docker compose up -d --wait
docker compose ps
.\mvnw.cmd spring-boot:run
```

В выводе `docker compose ps` оба сервиса должны быть `healthy`.

Страница Адрес
| Заказы и кухонная доска | [http://localhost:8080/orders](http://localhost:8080/orders) |
| Закупки | [http://localhost:8080/purchasing](http://localhost:8080/purchasing) |
| Склад | [http://localhost:8080/inventory](http://localhost:8080/inventory) |
| Аналитика | [http://localhost:8080/analytics](http://localhost:8080/analytics) |

Flyway применяет при старте приложения. Таблица ClickHouse `analytics.completed_orders` создаётся при первом запросе к отчёту или первой выгрузке. Docker Compose поднимает обе базы. Spring Boot автоматически подключает PostgreSQL, а модуль аналитики использует отдельное JDBC-подключение к ClickHouse.

Для остановки приложения нажми `Ctrl+C` в его терминале. Чтобы приостановить базы с сохранением данных в контейнерах, выполни `docker compose stop`. Для следующего запуска снова выполни команды выше.

## Сценарий проверки в браузере

Примеры с остатком 7 кг предполагают, что у выбранного продукта до проверки нет других пригодных партий. На существующей базе сравнивай изменения по конкретным партиям и запоминай исходные значения. Сроки и отчётный период определяются по часовому поясу ресторана `Europe/Moscow`.

### 1. Закупки

1. В [«Закупках»](http://localhost:8080/purchasing) создай черновик без позиций. Кнопка отправки станет доступна после добавления строки.
2. Создай заказ с двумя строками одного продукта на **3 кг** и **4 кг**. Нажми **«Отправить поставщику» → «Поставщик подтвердил» → «Зарегистрировать отгрузку» → «Зарегистрировать прибытие»**.
3. Укажи для партии 3 кг более ранний действующий срок, например завтра, а для партии 4 кг — более поздний. Нажми **«Подтвердить качество» → «Принять и оприходовать»**. Поставка получит статус принятой, на складе появятся две партии. Повторный запрос приёмки через HTTP не увеличит запас.
4. Создай отдельный заказ, отправь его и нажми **«Поставщик отказал»**. Отгрузка станет недоступна, партии не появятся.
5. Доведи ещё одну поставку до прибытия. Нажми **«Зафиксировать брак» → «Отклонить и оформить возврат» → «Подтвердить возврат»**. Статус станет **«Возвращена»**, пригодный остаток останется прежним.

### 2. Склад

1. В [«Складе»](http://localhost:8080/inventory) открой карточку продукта с двумя принятыми партиями. Если пригодный остаток состоял из 3 и 4 кг, введи **5 кг** и нажми **«Списать по FEFO»**. В партии с ближайшим сроком останется **0 кг**, во второй — **2 кг**. В журнале будут движения расхода.
2. Введи **2,001 кг** при доступных 2 кг. Склад отклонит расход, остаток сохранится. На карточке с **0 кг** форма тоже доступна. Попытка списать **1 кг** покажет сообщение о нехватке и не создаст движение.
3. Когда пригодный остаток упадёт ниже порога, нажми **«Дефицит · подготовить закупку»**. Форма закупки откроется с выбранным продуктом и предложенным количеством. Решение об отправке принимает менеджер.
4. В карточке продукта укажи фактическое количество по пригодным партиям и нажми **«Зафиксировать подсчёт»**. Проверь расхождения и нажми **«Скорректировать остатки»**. Остатки примут указанные значения. Попытка повторно применить тот же подсчёт будет отклонена.
5. Зафиксируй ещё один подсчёт и до корректировки сделай расход этого продукта. Подсчёт пометится как устаревший. Для корректировки потребуется свежий подсчёт.
6. При наличии просроченной партии нажми на странице склада **«Списать просрочку»**. Просроченный остаток обнулится, в журнале появится списание. Партия со сроком годности **сегодня** ещё пригодна. Автоматическое списание запускается в 00:05 по времени ресторана при работающем приложении. Готовый сценарий с просрочкой есть в складском тесте ниже.

### 3. Заказы и кухня

1. В [«Заказах»](http://localhost:8080/orders) нажми **«Новый заказ»**. Добавь два блюда, измени количество одной позиции, удали и вновь добавь другую. Состав и сумма пересчитываются. Пустой черновик передать на кухню нельзя.
2. Нажми **«Передать на кухню»**. Заказ появится на кухонной доске, его состав и цены зафиксируются. Повторная отправка и изменение состава после размещения отклоняются.
3. Нажми **«Начать приготовление»** и отметь готовность первой позиции. Заказ ещё готовится, выдача недоступна. После готовности второй позиции появится кнопка **«Выдать заказ»**.
4. Выдай заказ. Он появится в истории со статусом **«Выдан»**. Повторная выдача отклоняется.
5. Для демонстрации отмены создай отдельный заказ и отмени его до начала приготовления. Отменённый заказ появится в истории. Для другого заказа начни приготовление. Кнопка отмены исчезнет, а прямой запрос отмены вернёт отказ.

Демо-меню содержит бургер за **245,50 ₽**, картофель фри за **99,90 ₽** и лимонад за **120,00 ₽**. Два бургера и одна порция фри дают заказ на **590,90 ₽**.

### 4. ClickHouse и восстановление

1. Открой [«Аналитику»](http://localhost:8080/analytics), выбери сегодняшний день и запомни итог. Выдай заказ и через несколько секунд обнови страницу. Количество увеличится на **1**, а сумма — на стоимость заказа. Отменённый заказ не влияет на отчёт.
2. Выбери период, исключающий дату выдачи. Заказ перестанет учитываться в отчёте. Обе введённые даты включены в период.
3. На демонстрационном запуске поставь ClickHouse на паузу.

   ```powershell
   docker compose pause clickhouse
   ```

   Выдай ещё один заказ. В заказах он будет **выдан**, а аналитика сообщит о временной недоступности.
4. Возобнови работу ClickHouse.

   ```powershell
   docker compose unpause clickhouse
   ```

   Обнови отчёт после фоновой выгрузки. Новый заказ появится в отчёте один раз. Фоновая задача проверяет очередь с интервалом 5 секунд.
5. Для показа повторной передачи запусти [тест повторной обработки](src/test/java/org/fastfood/CompletedOrdersAnalyticsTests.java). Он имитирует сбой после записи в ClickHouse и проверяет, что после повторной выгрузки количество и сумма не удваиваются.

## Проверки через HTTP

Команды выполняются в PowerShell при запущенном приложении. UUID возьми из адреса карточки заказа или поставки, а идентификаторы строк — из PostgreSQL. Для примеров задай только те переменные, которые используешь.

```powershell
$base = 'http://localhost:8080'
$supplyId = 'UUID принятой поставки'
$orderId = 'UUID заказа'
$lineId = 'UUID позиции заказа'

# Повтор приёмки уже принятой поставки
curl.exe -i -X POST "$base/purchasing/$supplyId/accept"

# Расход 1 кг, в том числе проверка отказа при нулевом запасе томатов
curl.exe -i -d "quantity=1" "$base/inventory/tomato/consume"

# Передача черновика через JSON API
curl.exe -i -X POST "$base/orders/$orderId/place"

# Изменение уже размещённого заказа
curl.exe -i -d "quantity=7" "$base/orders/$orderId/lines/$lineId/quantity"

# Отмена после начала приготовления и выдача до готовности
curl.exe -i -X POST "$base/orders/$orderId/cancel"
curl.exe -i -X POST "$base/orders/$orderId/complete"
```

JSON-маршрут `/orders/{id}/place` возвращает `409 Conflict` для пустого или уже размещённого заказа и `404 Not Found` для неизвестного UUID. HTML-формы обычно отвечают перенаправлением на карточку, в том числе при отказе. Результат смотри в сообщении на карточке и в БД.

### Маршруты

Запросы к HTML-формам используют `application/x-www-form-urlencoded`. Переменные в фигурных скобках заменяются UUID или кодом продукта.

| Операция | Метод и путь | Параметры |
|---|---|---|
| Список закупок, карточка поставки | `GET /purchasing`, `GET /purchasing/{id}` | `product` необязателен для формы пополнения |
| Создать черновик закупки, добавить строку | `POST /purchasing/drafts`, `POST /purchasing/{id}/lines` | Для черновика `supplier` и необязательная пара `product` + `quantity`. Для строки `product` и `quantity` |
| Провести поставку | `POST /purchasing/{id}/{action}` | Действия `send`, `confirm`, `decline`, `dispatch`, `arrive`, `accept`, `return`, `confirm-return` |
| Проверить поставку | `POST /purchasing/{id}/inspect` | `passed=true` и пары `lineId`, `expiry` для каждой строки. Для отрицательной проверки достаточно `passed=false` |
| Просмотреть склад или продукт | `GET /inventory`, `GET /inventory/{code}` | Коды демопродуктов `beef`, `potato`, `tomato` |
| Расход и списание просрочки | `POST /inventory/{code}/consume`, `POST /inventory/write-off` | Для расхода `quantity` |
| Инвентаризация и корректировка | `POST /inventory/{code}/stocktakes`, `POST /inventory/{code}/stocktakes/{id}/adjust` | Для подсчёта `revision` и пары `batchId`, `counted` |
| Доска, карточка, новый заказ | `GET /orders`, `GET /orders/{id}`, `POST /orders/drafts` | Для черновика параметры не нужны |
| Изменить состав заказа | `POST /orders/{id}/lines`, `POST /orders/{id}/lines/{lineId}/quantity`, `POST /orders/{id}/lines/{lineId}/remove` | Для добавления `dishCode` и `quantity`. Для изменения `quantity` |
| Передача на кухню и приготовление | `POST /orders/{id}/send`, `POST /orders/{id}/start`, `POST /orders/{id}/lines/{lineId}/ready` | UUID в пути |
| Выдача и отмена | `POST /orders/{id}/complete`, `POST /orders/{id}/cancel` | UUID в пути |
| JSON API для заказов | `POST /orders`, `POST /orders/{id}/place` | Создание принимает пустое тело или объект с `items`, содержащим `name`, `quantity` и `unitPrice` |
| Отчёт | `GET /analytics` | `from` и `to` в формате `YYYY-MM-DD` |

## Просмотр баз

### PostgreSQL

Из корня проекта выполни:

```powershell
docker compose exec postgres psql -U myuser -d mydatabase
```

В консоли `psql`:

```sql
\dt
\d customer_orders

SELECT id, supplier, status FROM supply_orders ORDER BY created_at DESC;
SELECT id, source_line_id, product_code, expires_on, quantity FROM inventory_batches;
SELECT batch_id, kind, quantity_delta, recorded_at FROM inventory_movements ORDER BY recorded_at DESC;
SELECT id, product_code, stock_revision, taken_at, applied_at FROM inventory_stocktakes;
SELECT id, status, created_at FROM customer_orders ORDER BY created_at DESC;
SELECT order_id, name, quantity, unit_price, ready FROM customer_order_items;
SELECT order_id, completed_at, total_amount, exported_at
FROM customer_order_completions ORDER BY completed_at DESC;

\q
```

`exported_at` пуст, пока выдача ждёт передачи в ClickHouse. После успешной выгрузки в поле появляется время отметки.

Для просмотра мышкой зарегистрируй сервер в pgAdmin. Хост — `127.0.0.1`, пользователь — `myuser`, пароль — `secret`, поле **Maintenance database** — `mydatabase`. Порт слева в выводе `docker compose port postgres 5432`. В pgAdmin открой **Databases → mydatabase → Schemas → public → Tables**, затем **View/Edit Data → First 100 Rows** на нужной таблице. В Docker Desktop можно открыть **Containers → fastfood-network → postgres → Exec** и выполнить `psql -U myuser -d mydatabase`.

### ClickHouse

```powershell
docker compose exec clickhouse clickhouse-client --user analytics --password analytics_dev --database analytics
```

```sql
SHOW TABLES;
DESCRIBE TABLE completed_orders;

SELECT order_id, completed_at, total_amount
FROM completed_orders
ORDER BY completed_at DESC
LIMIT 20;

SELECT count() AS orders, sum(amount) AS total
FROM (
    SELECT order_id, max(total_amount) AS amount
    FROM completed_orders
    GROUP BY order_id
);
```

Последний запрос показывает итог за всё время с однократным учётом заказа. При сравнении с веб-отчётом учитывай выбранный период. Через Docker Desktop тот же клиент доступен на вкладке **Exec** контейнера `clickhouse`.

## Архитектура

Приложение развёртывается как **модульный монолит**. `purchasing`, `inventory`, `orders`, `analytics` и `outbox` 
находятся в одном приложении и разделены по ответственности. 
Пакеты `domain` содержат бизнес-правила, `application` — сценарии и порты, `infrastructure` — веб-контроллеры и JDBC-адаптеры.

**Модульный монолит и порты/адаптеры** | AcceptProducts вызывает [ReceiveStock](src/main/java/org/fastfood/inventory/application/ReceiveStock.java). Приёмка и складские движения фиксируются одной транзакцией PostgreSQL. [CustomerOrderRepository](src/main/java/org/fastfood/orders/application/CustomerOrderRepository.java) — порт, а [JdbcCustomerOrderRepository](src/main/java/org/fastfood/orders/infrastructure/JdbcCustomerOrderRepository.java) — его адаптер. | Тест отката при ошибке в одной строке поставки и [архитектурные проверки](src/test/java/org/fastfood/ArchitectureTests.java) границ и отсутствия циклов. |
**CQRS в аналитике выданных заказов** | [OrderWorkflow](src/main/java/org/fastfood/orders/application/OrderWorkflow.java) выполняет команду выдачи и меняет модель записи в PostgreSQL. [CompletedOrdersReport](src/main/java/org/fastfood/analytics/application/CompletedOrdersReport.java) читает отдельную модель из ClickHouse через порт запроса. | Обработчик команды, обработчик запроса, данные в обеих базах и обновление отчёта после выдачи. |
**Transactional Outbox** | Факт выдачи сохраняется в `customer_order_completions` в одной транзакции со статусом заказа. [ExportOrderCompletions](src/main/java/org/fastfood/outbox/application/ExportOrderCompletions.java) выгружает незавершённые факты в ClickHouse и выставляет `exported_at`. [Запрос отчёта](src/main/java/org/fastfood/analytics/infrastructure/ClickHouseCompletedOrders.java) группирует записи по `order_id`. | Выдача при недоступном ClickHouse, восстановление выгрузки и тест повторной передачи без двойного учёта. |

## Тесты

При работающем Docker Desktop выполни:

```powershell
.\mvnw.cmd verify
```

Ожидаемый результат — **25 тестов, 0 ошибок, `BUILD SUCCESS`**.
Интеграционные тесты запускают временные базы через Testcontainers.

```powershell
# Заказы и жизненный цикл
.\mvnw.cmd '-Dtest=FastFoodApplicationTests' test

# Приёмка, возврат, FEFO и инвентаризация
.\mvnw.cmd '-Dtest=PurchasingInventoryTests' test

# Аналитика, границы периода, повторная выгрузка и восстановление
.\mvnw.cmd '-Dtest=CompletedOrdersAnalyticsTests' test

# Только повторная передача после сбоя подтверждения
.\mvnw.cmd '-Dtest=CompletedOrdersAnalyticsTests#showsCompletedOrdersInBrowserAndRecoversAfterAnUnacknowledgedWrite' test

# Границы домена, приложения и модулей
.\mvnw.cmd '-Dtest=ArchitectureTests' test
```

Отчёты Surefire находятся в `target/surefire-reports`. 
Для короткой демонстрации пройди цепочку **приёмка → склад → отказ в списании → возврат → выдача → отчёт**. 
Затем покажи допустимую и запрещённую отмену, восстановление ClickHouse и результат теста повторной передачи.
