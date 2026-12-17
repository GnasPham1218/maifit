import { Layers, Smartphone, Sun, Utensils, type LucideIcon } from 'lucide-react';

const TIPS: { icon: LucideIcon; title: string; why: string }[] = [
  {
    icon: Smartphone,
    title: 'Nghiêng máy khoảng 45°, cách món một cánh tay',
    why: 'AI thấy được cả độ sâu của tô. Chụp thẳng từ trên xuống thì không.',
  },
  {
    icon: Utensils,
    title: 'Để đũa hoặc thìa cạnh món ăn',
    why: 'Có vật quen thuộc để so, AI đoán kích thước dễ hơn.',
  },
  {
    icon: Layers,
    title: 'Đừng để rau thịt che hết cơm',
    why: 'Phần nào không thấy, AI chỉ có thể đoán mò.',
  },
  {
    icon: Sun,
    title: 'Đủ sáng, thấy trọn miệng tô hoặc đĩa',
    why: 'Mỗi ảnh một bữa, để món của người khác ra xa.',
  },
];

// How to take a photo the AI can read, shown before the camera opens. Each tip says why, so it is worth doing.
export function PhotoGuide() {
  return (
    <div className="grid gap-3 rounded-2xl bg-soft p-4 text-sm">
      <p className="font-semibold">Chụp sao cho AI đoán đúng</p>
      <ul className="grid gap-3">
        {TIPS.map(({ icon: Icon, title, why }) => (
          <li key={title} className="flex gap-3">
            <Icon aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-link" />
            <div>
              <p className="font-medium">{title}</p>
              <p className="text-muted">{why}</p>
            </div>
          </li>
        ))}
      </ul>
      <p className="text-muted">AI chỉ gợi ý món và số gram. Calo tính từ bảng dữ liệu, bạn kiểm tra lại trước khi lưu.</p>
    </div>
  );
}
