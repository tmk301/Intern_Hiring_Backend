ALTER TABLE jobs ADD COLUMN IF NOT EXISTS currency VARCHAR(50);
ALTER TABLE jobs ADD COLUMN IF NOT EXISTS mode VARCHAR(50);

-- Extract Mode from description: "Hình thức làm việc: Làm việc từ xa"
UPDATE jobs 
SET mode = 'Remote'
WHERE description LIKE '%Làm việc từ xa%';

UPDATE jobs 
SET mode = 'Hybrid'
WHERE description LIKE '%Làm việc kết hợp%';

UPDATE jobs 
SET mode = 'On-site'
WHERE description LIKE '%Làm việc tại văn phòng%';

-- Cleanup description (remove the "Hình thức làm việc: ... \n\n" part if present)
UPDATE jobs
SET description = REGEXP_REPLACE(description, '^Hình thức làm việc:.*?\n\n', '')
WHERE description LIKE 'Hình thức làm việc:%';

-- Extract Currency
UPDATE jobs SET currency = 'VND' WHERE salary LIKE '%VND%';
UPDATE jobs SET currency = 'USD' WHERE salary LIKE '%USD%';

-- Convert Salary to keys
UPDATE jobs SET salary = 'under-5m' WHERE salary LIKE 'Dưới 5 triệu%';
UPDATE jobs SET salary = '5m-10m' WHERE salary LIKE 'Từ 5 đến 10 triệu%';
UPDATE jobs SET salary = '10m-15m' WHERE salary LIKE 'Từ 10 đến 15 triệu%';
UPDATE jobs SET salary = '15m-20m' WHERE salary LIKE 'Từ 15 đến 20 triệu%';
UPDATE jobs SET salary = '20m-30m' WHERE salary LIKE 'Từ 20 đến 30 triệu%';
UPDATE jobs SET salary = 'from-30m' WHERE salary LIKE 'Từ 30 triệu trở lên%';

-- Convert Experience to keys
UPDATE jobs SET experience = 'no-experience' WHERE experience = 'Chưa có kinh nghiệm';
UPDATE jobs SET experience = 'under-1-year' WHERE experience = 'Dưới 1 năm';
UPDATE jobs SET experience = '1-year' WHERE experience = '1 năm';
UPDATE jobs SET experience = '2-years' WHERE experience = '2 năm';
UPDATE jobs SET experience = '3-years' WHERE experience = '3 năm';
UPDATE jobs SET experience = 'over-3-years' WHERE experience = 'Trên 3 năm';

-- Convert Type to keys
UPDATE jobs SET type = 'Internship' WHERE type = 'Thực tập';
UPDATE jobs SET type = 'Part-time' WHERE type = 'Bán thời gian';
UPDATE jobs SET type = 'Full-time' WHERE type = 'Toàn thời gian';
UPDATE jobs SET type = 'Freelance' WHERE type = 'Tự do';
