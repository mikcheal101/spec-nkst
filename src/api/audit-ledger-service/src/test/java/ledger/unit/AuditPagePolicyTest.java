package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ledger.config.ErrorHandler;
import ledger.controller.AuditPagePolicy;
import ledger.controller.AuditPagePolicy.PageWindow;
import org.junit.jupiter.api.Test;

class AuditPagePolicyTest {

  @Test
  void clampZeroReturnsDefault() {
    assertEquals(AuditPagePolicy.DEFAULT_PAGE_SIZE, AuditPagePolicy.clamp(0));
  }

  @Test
  void clampNegativeReturnsDefault() {
    assertEquals(AuditPagePolicy.DEFAULT_PAGE_SIZE, AuditPagePolicy.clamp(-5));
  }

  @Test
  void clampNullReturnsDefault() {
    assertEquals(AuditPagePolicy.DEFAULT_PAGE_SIZE, AuditPagePolicy.clamp((Integer) null));
  }

  @Test
  void clampOverMaxReturnsMax() {
    assertEquals(100, AuditPagePolicy.clamp(250));
  }

  @Test
  void clampExactlyMaxReturnsMax() {
    assertEquals(100, AuditPagePolicy.clamp(100));
  }

  @Test
  void clampNormalPassesThrough() {
    assertEquals(20, AuditPagePolicy.clamp(20));
    assertEquals(50, AuditPagePolicy.clamp(Integer.valueOf(50)));
  }

  @Test
  void normalizePageZeroReturnsFirst() {
    assertEquals(1, AuditPagePolicy.normalizePage(0));
  }

  @Test
  void normalizePageNegativeReturnsFirst() {
    assertEquals(1, AuditPagePolicy.normalizePage(-3));
  }

  @Test
  void normalizePageNullReturnsFirst() {
    assertEquals(1, AuditPagePolicy.normalizePage((Integer) null));
  }

  @Test
  void normalizePageNormalPassesThrough() {
    assertEquals(2, AuditPagePolicy.normalizePage(2));
    assertEquals(3, AuditPagePolicy.normalizePage(Integer.valueOf(3)));
  }

  @Test
  void offsetPageOneIsZero() {
    assertEquals(0, AuditPagePolicy.offset(1, 20));
  }

  @Test
  void offsetPageTwoSkipsOnePage() {
    assertEquals(20, AuditPagePolicy.offset(2, 20));
  }

  @Test
  void offsetPageThreeSkipsTwoPages() {
    assertEquals(40, AuditPagePolicy.offset(3, 20));
  }

  @Test
  void offsetDefaultsResolveToZero() {
    assertEquals(0, AuditPagePolicy.offset((Integer) null, (Integer) null));
    assertEquals(0, AuditPagePolicy.resolve(null, null).offset());
  }

  @Test
  void sortConstantsFixStableOrder() {
    assertEquals("sequence,asc", AuditPagePolicy.SORT);
    assertEquals("sequence", AuditPagePolicy.SORT_FIELD);
    assertEquals("asc", AuditPagePolicy.SORT_DIRECTION);
    assertEquals("eventId", AuditPagePolicy.TIE_BREAK_FIELD);
  }

  @Test
  void pageWindowRecordCarriesPageSizeOffset() {
    PageWindow window = AuditPagePolicy.resolve(2, 20);
    assertEquals(2, window.page());
    assertEquals(20, window.size());
    assertEquals(20, window.offset());
  }

  @Test
  void resolveNormalizesAndClampsTogether() {
    PageWindow window = AuditPagePolicy.resolve(null, 500);
    assertEquals(1, window.page());
    assertEquals(100, window.size());
    assertEquals(0, window.offset());
  }

  @Test
  void resolveRejectsPageBelowOne() {
    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> AuditPagePolicy.resolve(0, 20));

    assertEquals("page", failed.fieldName());
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> AuditPagePolicy.resolve(-3, 20));
  }

  @Test
  void resolveRejectsSizeBelowOne() {
    ErrorHandler.ValidationFailedException failed = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> AuditPagePolicy.resolve(1, 0));

    assertEquals("size", failed.fieldName());
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> AuditPagePolicy.resolve(1, -5));
  }

  @Test
  void resolveDefaultsNullPageAndSize() {
    PageWindow window = AuditPagePolicy.resolve(null, null);

    assertEquals(1, window.page());
    assertEquals(AuditPagePolicy.DEFAULT_PAGE_SIZE, window.size());
    assertEquals(0, window.offset());
  }
}
