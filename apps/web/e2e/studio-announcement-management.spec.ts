import { mkdir } from 'node:fs/promises';

import { selectComputerTab } from './computer-navigation';
import { expect, test, type Page } from './hermetic-fixtures';
import { gotoFixture } from './support';

const evidence = process.env.LOFT_W1_EVIDENCE;
async function capture(page: Page, name: string) {
  await page.evaluate(() => document.fonts.ready);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  if (evidence) { await mkdir(evidence, { recursive: true }); await page.screenshot({ path: `${evidence}/${name}.png`, fullPage: true }); }
}
for (const width of [1920, 412, 360]) {
  test.describe(`${width}px announcements`, () => {
    test.use({ viewport: { width, height: width === 1920 ? 1080 : 915 } });
    test('owner creates, edits, takes down and reposts plain-text announcements', async ({ page }) => {
      await gotoFixture(page, '/e2e/fixtures/studio-announcement-management.html');
      await selectComputerTab(page, 'announcements');
      await expect(page.getByText('게시 중 4개 · 최대 10개')).toBeVisible();
      const nav = page.locator('.game-window-grouped-nav');
      if (width === 1920) {
        const heading = nav.getByRole('tab', {name: '공지', exact: true});
        await expect(nav.getByText('알리기', { exact: true })).toBeVisible();
        await expect(heading).not.toHaveClass(/game-window-category-label/);
        await expect(heading).toHaveAttribute('aria-selected', 'true');
      } else {
        await expect(nav.getByRole('group', {name: '작업실 관리'})).toBeVisible();
        await expect(nav.getByRole('tablist')).toHaveCount(1);
        await expect(nav.getByRole('button', {name: '알리기', exact: true})).toHaveAttribute('aria-pressed', 'true');
      }
      const rowTitle = page.locator('[data-announcement-row] h3').first();
      expect(await rowTitle.evaluate(el => getComputedStyle(el).wordBreak)).toBe('keep-all');
      await expect(page.getByText('예약됨')).toBeVisible();
      await capture(page, `owner-${width}`);
      await page.getByRole('button', { name: '+ 공지 쓰기' }).click();
      const form = page.getByRole('dialog', { name: '공지 쓰기', exact: true });
      await expect(form.getByRole('checkbox', { name: /기간 없이/ })).toBeDisabled();
      await expect(form.getByRole('checkbox', { name: /맨 위에/ })).toBeDisabled();
      await form.getByLabel('제목', { exact: true }).fill('새 공지😀');
      await form.getByLabel('내용', { exact: true }).fill('<b>첫 줄</b>\n둘째 줄');
      await expect(form.getByText('5 / 40')).toBeVisible();
      await capture(page, `form-${width}`);
      await form.getByRole('button', { name: '올리기' }).click();
      await expect(page.getByText('공지를 저장했어요.')).toBeVisible();
      const row = page.getByRole('listitem').filter({ hasText: '새 공지😀' });
      await expect(row.locator('b')).toHaveCount(0);
      await row.getByRole('button', { name: '고치기' }).click();
      await page.getByLabel('제목', { exact: true }).fill('고친 공지');
      await page.getByRole('dialog', { name: '공지 고치기', exact: true }).getByRole('button', { name: '고치기' }).click();
      const changed = page.getByRole('listitem').filter({ hasText: '고친 공지' });
      await changed.getByRole('button', { name: '내리기' }).click();
      await page.getByRole('dialog', { name: '공지를 내릴까요?' }).getByRole('button', { name: '내리기' }).click();
      await expect(changed).toHaveCount(0);
      await page.getByRole('button', { name: '지난 공지 2개 보기 ›' }).click();
      await page.getByRole('listitem').filter({ hasText: '고친 공지' }).getByRole('button', { name: '다시 걸기' }).click();
      await page.getByRole('dialog', { name: '공지 쓰기', exact: true }).getByRole('button', { name: '올리기' }).click();
      await expect(page.getByRole('listitem').filter({ hasText: '고친 공지' })).toBeVisible();
    });
    test('admin manages public notices and moderates allocated notices', async ({ page }) => {
      await gotoFixture(page, '/e2e/fixtures/studio-announcement-management.html?view=admin');
      await page.getByRole('tab', { name: '공개 작업실 공지' }).click();
      await expect(page.getByRole('button', { name: /공개 작업실 1.*게시 중 1개/ })).toBeVisible();
      await expect(page.getByText('금요일 밤 공개 감상회')).toBeVisible();
      await expect(page.getByText('게시 중 1개 · 최대 10개', { exact: true })).toBeVisible();
      await capture(page, `admin-${width}`);
      await page.getByRole('button', { name: '+ 공지 쓰기' }).click();
      await page.getByLabel('제목', { exact: true }).fill('관리자 새 공지');
      await page.getByRole('button', { name: '올리기' }).click();
      await expect(page.getByText('관리자 새 공지', { exact: true })).toBeVisible();
      await page.getByRole('tab', { name: '분양 작업실' }).click();
      await expect(page.getByRole('button', { name: '공지 4개' })).toBeVisible();
      await capture(page, `admin-link-${width}`);
      await page.getByRole('button', { name: '공지 4개' }).click();
      const moderation = page.getByRole('dialog', { name: '새벽작업실 공지' });
      await expect(moderation.getByText('오늘 밤 9시 라이브')).toBeVisible();
      await expect(moderation.getByText('게시 중 4개', { exact: true })).toBeVisible();
      await expect(moderation.getByText(/최대 10개/)).toHaveCount(0);
      await expect(moderation.getByRole('button', { name: '고치기' })).toHaveCount(0);
      await expect(moderation.getByRole('button', { name: '+ 공지 쓰기' })).toHaveCount(0);
      await capture(page, `admin-moderation-${width}`);
      await moderation.getByRole('button', { name: '내리기', exact: true }).first().click();
      await page.getByRole('dialog', { name: '공지를 내릴까요?' }).getByRole('button', { name: '내리기' }).click();
      await expect(moderation.getByText('공지를 내렸어요.')).toBeVisible();
    });
  });
}

for (const width of [1920, 1280]) {
  test(`admin navigation stays on one row across panels at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1080 });
    await gotoFixture(page, '/e2e/fixtures/studio-announcement-management.html?view=admin');
    const navigation = page.getByRole('tablist');
    await expect(navigation.getByRole('tab')).toHaveCount(9);
    const assertSingleRow = async () => {
      const boxes = await navigation.getByRole('tab').evaluateAll(tabs => tabs.map(tab => {
        const { top, bottom } = tab.getBoundingClientRect(); return { top, bottom };
      }));
      expect(boxes).toHaveLength(9);
      expect(new Set(boxes.map(box => box.top)).size).toBe(1);
      return navigation.boundingBox();
    };
    const initial = await assertSingleRow();
    await capture(page, `admin-applications-${width}`);
    await page.getByRole('tab', { name: '공개 작업실 공지' }).click();
    await expect(page.getByText('금요일 밤 공개 감상회')).toBeVisible();
    const announcements = await assertSingleRow();
    expect(announcements?.width).toBe(initial?.width);
    expect(announcements?.x).toBe(initial?.x);
    await capture(page, `admin-${width}`);
  });
}
