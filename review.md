# Dineiro review based on specs.md

## Issues

### Functional Spec - Product Level

#### Product Requirements (FR)

##### FR01

1. FR01 says "optional **color** (for charts)" but Wallet line in Forecast dashboard doesn't follow the Wallet's color.
2. Can't delete Wallet physically: `WARN 19540 --- [dineiro] [nio-8080-exec-2] c.d.exception.GlobalExceptionHandler     : Constraint violation mapped to 409: could not execute statement [[SQLITE_CONSTRAINT_FOREIGNKEY] A foreign key constraint failed (FOREIGN KEY constraint failed)] [delete from account where id=?]`. Could not reproduce this issue again.

##### FR03

1. No Currency option when creating a Transaction in Transaction screen
2. Can't select an internal Wallet as destination in Transaction screen, so it's impossible to make a TRANSFER type transaction
3. Can create a Transaction with no source (Income) or destination (Expense)
4. Can create a Transaction with negative value
5. Should be able to delete a Transaction, but it's not in specs.md
6. When creating an Income and using free text, free text should be Source not Destination. Destination should be the selected wallet, currently free text writes over it.
7. Should add description field for Transaction

##### FR05

1. When trying to create an Income Recurring Transaction: "For INCOME transactions, the Destination must be an internal account.". There's no way to select a destination, only a wallet. When creating a Recurring Transaction all the options for a regular Transaction should be displayed.
2. Can create a Recurring Expense with no destination
3. Can't select a destination, so a Recurring Transfer transaction is not possible
4. Can't select Ending Date for a Recurring Transfer. Actually, the first option should be a set amount of times the Transfer repeats (X Days, Weeks, Months or Years) instead of start/end date, those should be the second and optional. The start date should always be asked, then the user should choose for how long it repeats (X Days, Weeks, Months or Years) OR the end date OR infinite.
5. The automatic confirmation should be automatic, no need to click on the checkbox, it should be implied.
6. There should be no need to confirm a occurrence, only to skip it if the user wants

##### FR07

1. Line color doesn't follow Wallet's color
2. Should be able to select start date in the chart, default to current date
3. Should be able to select end date in the chart
4. Chart should have separate lines for each wallet and a line combining all the wallets
5. Should have current ballance in each wallet and all the wallets combined

#### Non-functional Requirements

##### NFR05

1. Should be NFR04 as old NFR04 was moved.
2. A conversion rate for the same currency as base currency should not be needed
3. Should be able to delete a conversion rate

### Functional Spec - Domain Level

#### Domain rules

##### 4.3

1. Rule 2 says "A transfer is an entity with two sides", but it's possible to make a Transaction with no source or destination

##### 4.4

1. Exchange rate between base and base should be 1 and defined automatically, not manually

##### 4.5

1. Can't set Forecast start date on front end
2. Can't set custom Forecast end date on front end
3. Forecast initial balance should be balance on start date

##### 4.6

1. Can't select Recurring Transaction destination in front end. This causes an error when trying to create a Recurring Income or Transfer.
2. Item 2 in "Occurrence generation" explicitly says that the recurrence should be defined by amount of time, but front end does not provide this feature or any end date at all

##### 4.9

1. Can't delete Transaction in front end
