import { MAP_STATUSES, countByRegion, pointStyle, regionCorners } from './map-data';
import { MapPoint, Region } from './map-models';

const north: Region = { id: 'n', name: 'Americana Norte', bounds: { latMin: -22.735, latMax: -22.67, lonMin: -47.4, lonMax: -47.24 } };
const south: Region = { id: 's', name: 'Americana Sul', bounds: { latMin: -22.8, latMax: -22.735, lonMin: -47.4, lonMax: -47.24 } };

function point(region: Region, status: MapPoint['status'], publicId = `${region.id}-${status}`): MapPoint {
  return { publicId, region: { id: region.id, name: region.name }, latitude: -22.739, longitude: -47.331, status };
}

describe('map-data', () => {
  it('scn_rf04_9_regionBoundsBecomeRectangleCorners', () => {
    expect(regionCorners(south)).toEqual([
      [-22.8, -47.4],
      [-22.735, -47.24],
    ]);
  });

  it('scn_rf04_9_pointStyleHasColorAndLabelForEachOpenStatus', () => {
    expect(MAP_STATUSES).toEqual(['REGISTERED', 'UNDER_REVIEW', 'IN_PROGRESS']);
    const styles = MAP_STATUSES.map(pointStyle);
    expect(styles.map((s) => s.label)).toEqual(['Registrada', 'Em análise', 'Em atendimento']);
    expect(new Set(styles.map((s) => s.color)).size).toBe(3);
    for (const style of styles) {
      expect(style.color).toMatch(/^#[0-9a-f]{6}$/);
    }
  });

  it('scn_rf04_9_countsByRegionAndStatusIncludingEmptyRegions', () => {
    const rows = countByRegion(
      [north, south],
      [point(south, 'REGISTERED', 'a'), point(south, 'REGISTERED', 'b'), point(south, 'IN_PROGRESS'), point(north, 'UNDER_REVIEW')],
    );

    expect(rows).toEqual([
      { region: north, total: 1, counts: { REGISTERED: 0, UNDER_REVIEW: 1, IN_PROGRESS: 0 } },
      { region: south, total: 3, counts: { REGISTERED: 2, UNDER_REVIEW: 0, IN_PROGRESS: 1 } },
    ]);
    expect(countByRegion([north], [])).toEqual([{ region: north, total: 0, counts: { REGISTERED: 0, UNDER_REVIEW: 0, IN_PROGRESS: 0 } }]);
  });

  it('scn_rf04_9_pointsOutsideTheListOrWithFinalStatusAreNotCounted', () => {
    const other: Region = { ...north, id: 'x' };
    const rows = countByRegion([north], [point(other, 'REGISTERED'), point(north, 'RESOLVED')]);

    expect(rows[0].total).toBe(0);
  });
});
